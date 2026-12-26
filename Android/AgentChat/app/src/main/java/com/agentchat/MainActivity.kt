package com.agentchat

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.agentchat.ui.*

class MainActivity : ComponentActivity() {
    private val vm: ChatVM get() = (application as App).chat

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Возврат из браузера после входа в MCP-коннектор: agentchat://oauth?code=… */
    private fun handleIntent(i: android.content.Intent?) {
        val uri = i?.data
        if (uri != null && uri.scheme == "agentchat" && uri.host == "oauth") com.agentchat.core.McpOAuth.deliver(uri)
        if (i?.getBooleanExtra("new_chat", false) == true) vm.newChat()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        handleIntent(intent)
        if (vm.settings.overlayEnabled && android.provider.Settings.canDrawOverlays(this)) com.agentchat.core.OverlayService.start(this)
        val crashFile = java.io.File(filesDir, "crash.txt")
        val crashText = runCatching { if (crashFile.exists()) crashFile.readText() else null }.getOrNull()
        setContent {
            AppTheme {
                var crash by remember { mutableStateOf(crashText) }
                crash?.let { CrashDialog(it) { crashFile.delete(); crash = null } }
                var settingsOpen by remember { mutableStateOf(false) }
                BackHandler(settingsOpen) { settingsOpen = false }
                Box(Modifier.fillMaxSize().background(C.bg).systemBarsPadding().imePadding()) {
                    AnimatedContent(
                        targetState = settingsOpen,
                        transitionSpec = {
                            if (targetState) (slideInHorizontally(tween(280)) { it } + fadeIn(tween(280))) togetherWith
                                (slideOutHorizontally(tween(280)) { -it / 4 } + fadeOut(tween(200)))
                            else (slideInHorizontally(tween(280)) { -it / 4 } + fadeIn(tween(280))) togetherWith
                                (slideOutHorizontally(tween(280)) { it } + fadeOut(tween(200)))
                        },
                        label = "screen",
                    ) { open ->
                        if (open) SettingsScreen(vm) { settingsOpen = false }
                        else ChatScreen(vm) { settingsOpen = true }
                    }
                }
            }
        }
    }
}
