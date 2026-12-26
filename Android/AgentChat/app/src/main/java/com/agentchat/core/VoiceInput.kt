package com.agentchat.core

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** Голосовой ввод через системное распознавание речи. Вызывать только из главного потока. */
class VoiceInput(private val ctx: Context) {
    private var rec: SpeechRecognizer? = null
    var listening by mutableStateOf(false); private set

    fun hasPermission() = ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    fun start(onText: (String) -> Unit, onError: (String) -> Unit) {
        if (!hasPermission()) { onError("Нет доступа к микрофону — разрешите в Настройки → Плавающий помощник"); return }
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) { onError("На устройстве нет службы распознавания речи"); return }
        stop()
        rec = SpeechRecognizer.createSpeechRecognizer(ctx).also { r ->
            r.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(t: Int, p: Bundle?) {}
                private fun text(b: Bundle?) = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                override fun onPartialResults(b: Bundle?) { text(b).takeIf { it.isNotBlank() }?.let(onText) }
                override fun onResults(b: Bundle?) { text(b).takeIf { it.isNotBlank() }?.let(onText); listening = false }
                override fun onError(code: Int) {
                    listening = false
                    if (code != SpeechRecognizer.ERROR_NO_MATCH && code != SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                        onError("Ошибка распознавания речи ($code)")
                }
            })
            r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            })
        }
        listening = true
    }

    fun stop() {
        runCatching { rec?.destroy() }
        rec = null
        listening = false
    }
}
