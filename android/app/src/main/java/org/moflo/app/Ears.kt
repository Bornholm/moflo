package org.moflo.app

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import org.moflo.core.Lang
import java.util.Locale

/**
 * L'écoute, sur appui du bouton seulement, et uniquement avec la reconnaissance
 * intégrée au téléphone : la voix ne part jamais ailleurs. Absente (avant
 * Android 12, ou sans modèle installé), le micro n'est pas proposé.
 */
class Ears(private val context: Context, private val lang: Lang) {
    val available = Build.VERSION.SDK_INT >= 31 && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
    private var engine: SpeechRecognizer? = null

    fun listen(onHeard: (String?) -> Unit) {
        if (!available || Build.VERSION.SDK_INT < 31) { onHeard(null); return }
        close()
        engine = SpeechRecognizer.createOnDeviceSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onResults(r: Bundle) { onHeard(r.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }) }
                override fun onError(error: Int) { onHeard(null) }
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(v: Float) {}
                override fun onBufferReceived(b: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onPartialResults(p: Bundle?) {}
                override fun onEvent(t: Int, p: Bundle?) {}
            })
            val here = Locale.getDefault()
            val tag = if (here.language == lang.name.lowercase()) here.toLanguageTag() else when (lang) { Lang.FR -> "fr-FR"; Lang.EN -> "en-US"; Lang.ES -> "es-MX" }
            startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM).putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag))
        }
    }

    fun close() { engine?.destroy(); engine = null }
}
