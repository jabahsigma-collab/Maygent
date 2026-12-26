package com.agentchat

import android.app.Application
import java.io.File

class App : Application() {
    /** Общий движок чата: живёт, пока жив процесс. */
    lateinit var chat: ChatVM

    override fun onCreate() {
        super.onCreate()
        // Любой вылет записывается в crash.txt; при следующем запуске приложение покажет отчёт
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            runCatching {
                File(filesDir, "crash.txt").writeText(
                    "${java.util.Date()}\nПоток: ${t.name}\n" + android.util.Log.getStackTraceString(e)
                )
            }
            prev?.uncaughtException(t, e)
        }
        chat = ChatVM(this)
        // Применить сохранённую тему сразу, до отрисовки UI
        com.agentchat.ui.C.applyTheme(chat.settings.theme == "light")
    }
}
