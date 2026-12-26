package com.agentchat.core

import android.animation.ValueAnimator
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.view.*
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import com.agentchat.App
import com.agentchat.MainActivity
import com.agentchat.ui.AppTheme
import com.agentchat.ui.OverlayUi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay

/** Что плавающее окно умеет просить у сервиса. */
interface OverlayHost {
    val expanded: Boolean
    val voice: VoiceInput
    val screenshotReady: Boolean
    fun setExpandedState(e: Boolean)
    fun setFocusable(f: Boolean)
    suspend fun screenshot(): Bitmap?
    fun openApp()
    fun close()
}

private class OverlayOwner : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val reg = LifecycleRegistry(this)
    private val ssc = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()
    init { ssc.performRestore(null); reg.currentState = Lifecycle.State.CREATED }
    fun resume() { reg.currentState = Lifecycle.State.RESUMED }
    fun destroy() { reg.currentState = Lifecycle.State.DESTROYED; store.clear() }
    override val lifecycle: Lifecycle get() = reg
    override val savedStateRegistry: SavedStateRegistry get() = ssc.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store
}

/**
 * Плавающий помощник поверх экрана: маленькое окно с полем ввода, микрофоном и кнопкой отправки.
 * После отправки раскрывается в большое окно с ответом, которое можно двигать и растягивать.
 */
class OverlayService : Service(), OverlayHost {
    private lateinit var wm: WindowManager
    private lateinit var params: WindowManager.LayoutParams
    private var root: FrameLayout? = null
    private var compose: ComposeView? = null
    private var resizeView: View? = null
    private val owner = OverlayOwner()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var capture: ScreenCapture? = null
    private var density = 1f
    private var expW = 0
    private var expH = 0

    override var expanded: Boolean by mutableStateOf(false)
        private set
    override val screenshotReady: Boolean get() = captureOn
    override lateinit var voice: VoiceInput

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val rc = intent?.getIntExtra("rc", 0) ?: 0
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>("data")
        val withProjection = rc != 0 && data != null
        startForegroundCompat(withProjection || capture != null)
        if (withProjection) {
            runCatching {
                capture?.release()
                val mpm = getSystemService(MediaProjectionManager::class.java)
                capture = ScreenCapture(this, mpm.getMediaProjection(rc, data!!))
                captureOn = true
            }.onFailure { captureOn = false }
        }
        if (intent?.action == ACTION_STOP_CAPTURE) { capture?.release(); capture = null; captureOn = false }
        if (root == null) addOverlay()
        return START_NOT_STICKY
    }

    private fun startForegroundCompat(projection: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("overlay", "Плавающий помощник", NotificationManager.IMPORTANCE_LOW))
        val pi = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, "overlay")
            .setSmallIcon(android.R.drawable.ic_menu_edit)
            .setContentTitle("AgentChat")
            .setContentText("Плавающий помощник включён")
            .setContentIntent(pi).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 29) {
            var type = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            if (projection) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            startForeground(2, n, type)
        } else startForeground(2, n)
    }

    // ---------------------------------------------------------------- окно

    private fun addOverlay() {
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        density = resources.displayMetrics.density
        voice = VoiceInput(this)
        expW = (330 * density).toInt(); expH = (440 * density).toInt()
        params = WindowManager.LayoutParams(
            (300 * density).toInt(), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (resources.displayMetrics.widthPixels - width) / 2
            y = (80 * density).toInt()
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
        }

        val chat = (application as App).chat
        val r = FrameLayout(this)
        r.setViewTreeLifecycleOwner(owner)
        r.setViewTreeSavedStateRegistryOwner(owner)
        r.setViewTreeViewModelStoreOwner(owner)
        val cv = ComposeView(this).apply {
            setContent { AppTheme { OverlayUi(chat, this@OverlayService) } }
        }
        r.addView(cv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))

        // Перетаскивание: невидимая нативная область над шапкой. Нативные события дают точные экранные координаты (rawX/rawY),
        // поэтому окно едет ровно за пальцем без дрожания.
        val drag = View(this)
        r.addView(drag, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, (36 * density).toInt()).apply {
            gravity = Gravity.TOP or Gravity.START
            marginEnd = (112 * density).toInt()
        })
        drag.setOnTouchListener(object : View.OnTouchListener {
            var sx = 0f; var sy = 0f; var px = 0; var py = 0
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; px = params.x; py = params.y }
                    MotionEvent.ACTION_MOVE -> {
                        params.x = px + (e.rawX - sx).toInt(); params.y = py + (e.rawY - sy).toInt()
                        wm.updateViewLayout(r, params)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> settle()
                }
                return true
            }
        })

        // Изменение размера: уголок справа снизу (виден только в раскрытом режиме)
        val grip = View(this).apply { visibility = View.GONE }
        r.addView(grip, FrameLayout.LayoutParams((44 * density).toInt(), (44 * density).toInt()).apply { gravity = Gravity.BOTTOM or Gravity.END })
        grip.setOnTouchListener(object : View.OnTouchListener {
            var sx = 0f; var sy = 0f; var w0 = 0; var h0 = 0
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                val dm = resources.displayMetrics
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; w0 = params.width; h0 = params.height }
                    MotionEvent.ACTION_MOVE -> {
                        params.width = (w0 + (e.rawX - sx)).toInt().coerceIn((240 * density).toInt(), dm.widthPixels)
                        params.height = (h0 + (e.rawY - sy)).toInt().coerceIn((240 * density).toInt(), dm.heightPixels)
                        expW = params.width; expH = params.height
                        wm.updateViewLayout(r, params)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> settle()
                }
                return true
            }
        })

        // Нажатие вне окна: отпускаем фокус и прячем клавиатуру, чтобы можно было вернуться в игру
        r.setOnTouchListener { _, e ->
            if (e.actionMasked == MotionEvent.ACTION_OUTSIDE) setFocusable(false)
            false
        }

        root = r; compose = cv; resizeView = grip
        wm.addView(r, params)
        owner.resume()
    }

    /** Плавно возвращает окно в пределы экрана. */
    private fun settle() {
        val r = root ?: return
        val dm = resources.displayMetrics
        val tx = params.x.coerceIn(0, (dm.widthPixels - r.width).coerceAtLeast(0))
        val ty = params.y.coerceIn(0, (dm.heightPixels - r.height).coerceAtLeast(0))
        if (tx == params.x && ty == params.y) return
        val sx = params.x; val sy = params.y
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 220; interpolator = DecelerateInterpolator()
            addUpdateListener {
                val f = it.animatedValue as Float
                params.x = (sx + (tx - sx) * f).toInt(); params.y = (sy + (ty - sy) * f).toInt()
                runCatching { wm.updateViewLayout(r, params) }
            }
            start()
        }
    }

    // ---------------------------------------------------------------- OverlayHost

    override fun setExpandedState(e: Boolean) {
        val r = root ?: return
        if (expanded == e) return
        expanded = e
        val cvp = compose!!.layoutParams as FrameLayout.LayoutParams
        if (e) {
            params.width = expW; params.height = expH
            cvp.height = FrameLayout.LayoutParams.MATCH_PARENT
            resizeView?.visibility = View.VISIBLE
        } else {
            params.width = (300 * density).toInt(); params.height = WindowManager.LayoutParams.WRAP_CONTENT
            cvp.height = FrameLayout.LayoutParams.WRAP_CONTENT
            resizeView?.visibility = View.GONE
        }
        compose!!.layoutParams = cvp
        wm.updateViewLayout(r, params)
        r.post { settle() }
    }

    override fun setFocusable(f: Boolean) {
        val r = root ?: return
        val cur = (params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) == 0
        if (cur == f) return
        params.flags = if (f) params.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        else params.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        wm.updateViewLayout(r, params)
        if (!f) runCatching {
            (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(r.windowToken, 0)
        }
    }

    override suspend fun screenshot(): Bitmap? {
        val c = capture ?: return null
        val r = root ?: return null
        r.visibility = View.INVISIBLE // чтобы само окно не попало на снимок
        delay(300)
        val bmp = c.capture()
        r.visibility = View.VISIBLE
        return bmp
    }

    override fun openApp() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun close() {
        (application as App).chat.update((application as App).chat.settings.copy(overlayEnabled = false))
        stopSelf()
    }

    override fun onDestroy() {
        runCatching { voice.stop() }
        capture?.release(); capture = null
        root?.let { runCatching { wm.removeView(it) } }
        root = null
        owner.destroy()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        /** Разрешены ли скриншоты (виден и настройкам, и окну). */
        var captureOn by mutableStateOf(false)
        const val ACTION_STOP_CAPTURE = "stop_capture"
        fun start(ctx: Context) {
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, OverlayService::class.java)) }
        }
        fun stop(ctx: Context) { runCatching { ctx.stopService(Intent(ctx, OverlayService::class.java)) } }
        fun startWithProjection(ctx: Context, resultCode: Int, data: Intent) {
            runCatching {
                ContextCompat.startForegroundService(
                    ctx, Intent(ctx, OverlayService::class.java).putExtra("rc", resultCode).putExtra("data", data)
                )
            }
        }
        fun stopCapture(ctx: Context) {
            runCatching { ContextCompat.startForegroundService(ctx, Intent(ctx, OverlayService::class.java).setAction(ACTION_STOP_CAPTURE)) }
        }
    }
}
