package com.agentchat

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** Виджет на рабочий стол: последнее сообщение + кнопки «открыть» и «новый чат». */
class ChatWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        refresh(context)
    }

    companion object {
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ChatWidget::class.java))
            if (ids.isEmpty()) return
            val app = context.applicationContext as App
            val last = runCatching { app.chat.messages.lastOrNull()?.text?.take(140) ?: "" }.getOrDefault("")
            ids.forEach { id ->
                val rv = RemoteViews(context.packageName, R.layout.widget)
                rv.setTextViewText(R.id.widget_last, last)

                val open = Intent(context, MainActivity::class.java)
                rv.setOnClickPendingIntent(
                    R.id.widget_root,
                    PendingIntent.getActivity(context, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
                )

                val new = Intent(context, MainActivity::class.java).putExtra("new_chat", true)
                rv.setOnClickPendingIntent(
                    R.id.widget_new,
                    PendingIntent.getActivity(context, 1, new, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE),
                )

                manager.updateAppWidget(id, rv)
            }
        }
    }
}
