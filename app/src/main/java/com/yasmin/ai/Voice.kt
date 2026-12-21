package com.yasmin.ai

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class Voice(private val ctx: Context, private val onSpeaking: (Boolean) -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private var rec: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(ctx) { tts?.language = Locale.getDefault() }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) { main.post { onSpeaking(true) } }
            override fun onDone(id: String?) { main.post { onSpeaking(false) } }
            @Deprecated("Deprecated in Java") override fun onError(id: String?) { main.post { onSpeaking(false) } }
        })
    }

    fun speak(text: String) {
        val t = tts ?: return
        val loc = if (text.any { it in '\u0900'..'\u097F' }) Locale("hi", "IN") else Locale.getDefault()
        t.language = loc
        t.voices?.filter { it.locale.language == loc.language && !it.isNetworkConnectionRequired }
            ?.firstOrNull { it.name.contains("female", true) || it.name.contains("-f-", true) }?.let { t.voice = it }
        t.speak(text.replace(Regex("[`*#]"), ""), TextToSpeech.QUEUE_FLUSH, null, "y")
    }

    /** Voice interruption: stops Yasmin mid-sentence. */
    fun interrupt() { if (tts?.isSpeaking == true) { tts?.stop(); onSpeaking(false) } }

    fun cancel() { rec?.destroy(); rec = null }

    fun listen(onText: (String) -> Unit, onEnd: () -> Unit) {
        interrupt()
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) { onEnd(); return }
        rec?.destroy()
        rec = SpeechRecognizer.createSpeechRecognizer(ctx).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(r: Bundle?) {
                    r?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(onText); onEnd()
                }
                override fun onError(e: Int) = onEnd()
                override fun onReadyForSpeech(p: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(p: Bundle?) {}
                override fun onEvent(t: Int, p: Bundle?) {}
            })
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-IN")
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "en-IN"))
        }
    }

    fun release() { tts?.shutdown(); rec?.destroy() }
}
