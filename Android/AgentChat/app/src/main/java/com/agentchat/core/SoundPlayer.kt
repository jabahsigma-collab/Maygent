package com.agentchat.core

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import java.io.File

/** Звук, когда ИИ закончил отвечать. Настраивается в «Настройки → Звук». */
object SoundPlayer {
    fun uriOf(s: AppSettings): Uri = when {
        s.soundUri.isBlank() -> RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        s.soundUri.startsWith("/") -> Uri.fromFile(File(s.soundUri))
        else -> Uri.parse(s.soundUri)
    }

    /** force = true — для кнопки «Проверить» (играет даже если звук выключен). */
    fun play(ctx: Context, s: AppSettings, force: Boolean = false) {
        if (!s.soundEnabled && !force) return
        runCatching {
            MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                )
                setDataSource(ctx, uriOf(s))
                setOnPreparedListener { it.start() }
                setOnCompletionListener { it.release() }
                setOnErrorListener { mp, _, _ -> mp.release(); true }
                prepareAsync()
            }
        }
    }

    fun titleOf(ctx: Context, s: AppSettings): String = when {
        s.soundName.isNotBlank() -> s.soundName
        s.soundUri.isBlank() -> "Системный по умолчанию"
        else -> runCatching { RingtoneManager.getRingtone(ctx, uriOf(s)).getTitle(ctx) }.getOrDefault("Свой звук")
    }
}
