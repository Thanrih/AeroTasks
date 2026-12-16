package app.casinha.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.casinha.ui.clay.ClayStyle
import app.casinha.ui.clay.clay
import app.casinha.ui.icons.CasinhaIcons
import app.casinha.ui.motion.LocalReducedMotion
import app.casinha.ui.theme.CasinhaColors

/** Divide o que foi falado em itens: "leite, pão e ovos" vira três. */
object SpokenItems {
    fun split(text: String, splitOnAnd: Boolean): List<String> {
        val joiners = if (splitOnAnd) Regex("\\s*(?:,|;|\\be depois\\b|\\bdepois\\b|\\be\\b)\\s*", RegexOption.IGNORE_CASE)
        else Regex("\\s*(?:,|;|\\be depois\\b|\\bdepois\\b)\\s*", RegexOption.IGNORE_CASE)
        return text.split(joiners)
            .map { it.trim().trimEnd('.', '!', '?').trim() }
            .filter { it.isNotEmpty() }
            .map { it.replaceFirstChar { c -> c.uppercase() }.take(120) }
    }
}

/**
 * Reconhecimento de fala do Android (pt-BR), usado enquanto o botão está pressionado.
 *
 * O reconhecedor encerra cada frase quando a pessoa faz uma pausa longa. Enquanto o botão
 * continua seguro ([held]), entregamos a frase como item e voltamos a ouvir na hora, então
 * cada pausa vira um item novo sem soltar o microfone.
 */
private class Listener(context: Context) {
    /** Botão pressionado (a escuta pode estar entre uma frase e a próxima). */
    var held by mutableStateOf(false)
    var listening by mutableStateOf(false)
    var level by mutableFloatStateOf(0f)
    var onPartial: (String) -> Unit = {}
    var onFinal: (String) -> Unit = {}
    var onProblem: (String) -> Unit = {}

    private val recognizer: SpeechRecognizer? =
        if (SpeechRecognizer.isRecognitionAvailable(context)) SpeechRecognizer.createSpeechRecognizer(context) else null

    val available get() = recognizer != null
    private val main = Handler(Looper.getMainLooper())
    private val again = Runnable { if (held) listen() }

    /** Volta a ouvir logo depois de uma frase; um respiro evita o erro de "ocupado". */
    private fun continueIfHeld(): Boolean {
        if (!held) return false
        main.removeCallbacks(again)
        main.postDelayed(again, 60)
        return true
    }

    init {
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = Unit
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) { level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f) }
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onError(error: Int) {
                listening = false; level = 0f
                Log.w("CasinhaVoice", "erro $error")
                // segurando e em silêncio: só continua ouvindo
                if ((error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                        error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) && continueIfHeld()) return
                held = false
                onProblem(
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Não entendi. Segure e fale de novo."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Permita o microfone para falar os itens."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Sem conexão para reconhecer a voz."
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "O microfone está ocupado. Tente de novo."
                        SpeechRecognizer.ERROR_CLIENT -> ""
                        else -> "Não deu para ouvir. Tente de novo."
                    },
                )
            }
            override fun onResults(results: Bundle?) {
                listening = false; level = 0f
                val best = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (best.isNotBlank()) onFinal(best)
                if (!continueIfHeld() && best.isBlank()) onProblem("Não entendi. Segure e fale de novo.")
            }
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    ?.takeIf { it.isNotBlank() }?.let(onPartial)
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
    }

    fun start() {
        held = true
        listen()
    }

    private fun listen() {
        val r = recognizer ?: return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "pt-BR")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            // uma pausa de ~1,5 s fecha a frase: vira um item e a escuta recomeça
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, PAUSE_MS)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, PAUSE_MS)
        }
        listening = true
        r.startListening(intent)
    }

    /** Soltou: encerra e entrega o que ainda estava sendo dito. */
    fun finish() {
        held = false
        main.removeCallbacks(again)
        if (listening) recognizer?.stopListening()
    }

    fun cancel() {
        held = false
        main.removeCallbacks(again)
        listening = false; level = 0f; recognizer?.cancel()
    }

    fun destroy() { main.removeCallbacks(again); recognizer?.destroy() }

    companion object { const val PAUSE_MS = 1500L }
}

/**
 * Botão de microfone: segure e fale; cada pausa longa vira um item, e soltar inclui o último.
 * Com leitor de tela, um toque duplo começa a ouvir e outro encerra.
 */
@Composable
fun VoiceHoldButton(
    onPartial: (String?) -> Unit,
    onHeard: (String) -> Unit,
    onHint: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val reduced = LocalReducedMotion.current
    val listener = remember { Listener(context.applicationContext) }
    DisposableEffect(Unit) { onDispose { listener.destroy() } }
    if (!listener.available) return

    val partial by rememberUpdatedState(onPartial)
    val heard by rememberUpdatedState(onHeard)
    val hint by rememberUpdatedState(onHint)
    listener.onPartial = { partial(it) }
    // entre uma frase e outra o campo volta para "Ouvindo…"
    listener.onFinal = { partial(if (listener.held) "" else null); heard(it) }
    listener.onProblem = { partial(null); if (it.isNotEmpty()) hint(it) }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        hint(if (ok) "Pronto. Segure o microfone e fale." else "Sem o microfone não dá para falar os itens.")
    }
    fun allowed(): Boolean {
        val ok = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!ok) permission.launch(Manifest.permission.RECORD_AUDIO)
        return ok
    }
    fun begin(): Boolean {
        if (!allowed()) return false
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        partial("")
        listener.start()
        return true
    }

    val on = listener.held || listener.listening
    val scale by animateFloatAsState(
        if (on) 1.14f else 1f,
        if (reduced) tween(120) else spring(dampingRatio = 0.55f, stiffness = 500f),
        label = "mic",
    )
    val ring by animateFloatAsState(if (on) listener.level else 0f, tween(90), label = "ring")

    Box(
        modifier = modifier
            .size(48.dp)
            .semantics {
                contentDescription = "Segure para falar"
                stateDescription = if (on) "Ouvindo" else ""
                onClick(label = if (on) "Parar e incluir" else "Falar") {
                    if (listener.held) listener.finish() else begin()
                    true
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        val t0 = System.currentTimeMillis()
                        val started = begin()
                        val released = tryAwaitRelease()
                        if (!started) return@detectTapGestures
                        when {
                            !released -> { listener.cancel(); partial(null) }
                            System.currentTimeMillis() - t0 < 350 -> {
                                listener.cancel(); partial(null)
                                hint("Segure o microfone enquanto fala.")
                            }
                            else -> {
                                listener.finish()
                                if (!listener.listening) partial(null)
                            }
                        }
                    },
                )
            }
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .drawBehind {
                if (on) {
                    val r = size.minDimension / 2f
                    drawCircle(CasinhaColors.PrimarySoft.copy(alpha = 0.45f), radius = r * (1.15f + 0.45f * ring))
                }
            }
            .clay(
                if (on) ClayStyle.Primary else ClayStyle.Soft,
                CircleShape,
                if (on) CasinhaColors.PrimaryDeep else CasinhaColors.PrimaryTint,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(CasinhaIcons.Mic, if (on) CasinhaColors.OnPrimary else CasinhaColors.PrimaryDeep, 22.dp)
    }
}
