package com.agentchat.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.RingtoneManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.agentchat.ChatVM
import com.agentchat.core.OverlayService
import com.agentchat.core.SoundPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ------------------------------------------------------------ Плавающий помощник

@Composable
internal fun OverlaySection(vm: ChatVM) {
    val s = vm.settings
    val ctx = LocalContext.current
    var canDraw by remember { mutableStateOf(Settings.canDrawOverlays(ctx)) }
    var mic by remember { mutableStateOf(ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    var msg by remember { mutableStateOf<String?>(null) }

    // вернулись из системных настроек — обновляем статусы и запускаем окно, если оно включено
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        canDraw = Settings.canDrawOverlays(ctx)
        mic = ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (vm.settings.overlayEnabled && canDraw) OverlayService.start(ctx)
    }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { mic = it }
    val projLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val d = res.data
        if (res.resultCode == Activity.RESULT_OK && d != null) {
            OverlayService.startWithProjection(ctx, res.resultCode, d); msg = "Скриншоты разрешены"
        } else msg = "Доступ к записи экрана не выдан"
    }

    Section("Плавающий помощник", Ic.Bolt) {
        Text("Маленькое окно поверх любого приложения или игры: поле ввода, голос и ответ ИИ. Окно двигается пальцем за верхнюю полоску, а в раскрытом виде растягивается за уголок.", color = C.textDim, fontSize = 13.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Показывать поверх экрана", color = C.text, fontWeight = FontWeight.Medium)
                Text(if (canDraw) "Разрешение «Поверх других окон» выдано" else "Нужно разрешение «Поверх других окон»", color = C.textDim, fontSize = 12.sp)
            }
            Switch(s.overlayEnabled, { on ->
                vm.update(s.copy(overlayEnabled = on))
                if (!on) OverlayService.stop(ctx)
                else if (canDraw) OverlayService.start(ctx)
                else {
                    msg = "Включите разрешение для AgentChat и вернитесь в приложение"
                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }, colors = sw())
        }
        if (mic) Text("Микрофон разрешён [OK] — кнопка слева от поля вводит текст голосом", color = C.textDim, fontSize = 13.sp)
        else Btn("Разрешить микрофон (для голосового ввода)", { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }, icon = Ic.Mic)

        if (OverlayService.captureOn) {
            Text("Скриншоты разрешены [OK] — удерживайте кнопку «отправить» в окне, появится «Отправить со скриншотом»", color = C.textDim, fontSize = 13.sp)
            Btn("Отключить скриншоты", { OverlayService.stopCapture(ctx); msg = "Скриншоты отключены" }, icon = Ic.Close)
        } else {
            Btn("Разрешить скриншоты экрана", {
                projLauncher.launch(ctx.getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent())
            }, icon = Ic.Camera, enabled = s.overlayEnabled && canDraw)
            if (!s.overlayEnabled) Text("Сначала включите плавающий помощник", color = C.textFaint, fontSize = 12.sp)
        }
        Text("Скриншот понимает только модель с поддержкой картинок.", color = C.textFaint, fontSize = 12.sp)
        msg?.let { Text(it, color = C.textDim, fontSize = 13.sp) }
    }
}

// ------------------------------------------------------------ Звук

@Composable
internal fun SoundSection(vm: ChatVM) {
    val s = vm.settings
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val ringtone = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        @Suppress("DEPRECATION")
        val uri = r.data?.getParcelableExtra<Uri>(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
        if (r.resultCode == Activity.RESULT_OK && uri != null) {
            val title = runCatching { RingtoneManager.getRingtone(ctx, uri).getTitle(ctx) }.getOrDefault("Системный звук")
            vm.update(vm.settings.copy(soundUri = uri.toString(), soundName = title))
        }
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) scope.launch {
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    val name = ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                        if (it.moveToFirst()) it.getString(0) else null
                    } ?: "звук"
                    val dst = File(ctx.filesDir, "answer_sound")
                    ctx.contentResolver.openInputStream(uri)!!.use { i -> dst.outputStream().use { o -> i.copyTo(o) } }
                    dst.absolutePath to name
                }.getOrNull()
            }
            if (saved != null) vm.update(vm.settings.copy(soundUri = saved.first, soundName = saved.second))
        }
    }

    Section("Звук ответа", Ic.Bolt) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Звук, когда ИИ закончил писать", color = C.text, fontWeight = FontWeight.Medium)
                Text(if (s.soundEnabled) SoundPlayer.titleOf(ctx, s) else "Выключен", color = C.textDim, fontSize = 12.sp)
            }
            Switch(s.soundEnabled, { vm.update(s.copy(soundEnabled = it)) }, colors = sw())
        }
        if (s.soundEnabled) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Системный", {
                    ringtone.launch(Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_NOTIFICATION)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                        putExtra(RingtoneManager.EXTRA_RINGTONE_TITLE, "Звук ответа")
                        if (s.soundUri.isNotBlank() && !s.soundUri.startsWith("/")) putExtra(RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(s.soundUri))
                    })
                }, icon = Ic.Bolt)
                Btn("Свой файл", { file.launch("audio/*") }, icon = Ic.File)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Btn("Проверить", { SoundPlayer.play(ctx, vm.settings, force = true) }, primary = true)
                Btn("По умолчанию", { vm.update(s.copy(soundUri = "", soundName = "")) })
            }
        }
    }
}
