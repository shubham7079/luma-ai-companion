package com.luma.companion.automation

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.luma.companion.MainActivity
import com.luma.companion.overlay.AvatarOverlayService
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import java.util.Locale

/** User-started foreground microphone service with local, streaming recognition. */
class GlobalVoiceService : Service(), RecognitionListener {
    private val handler = Handler(Looper.getMainLooper())
    private var model: Model? = null
    private var voskRecognizer: Recognizer? = null
    private var speechService: SpeechService? = null
    private var listeningEnabled = false
    private var recovering = false
    private var lastPartialAt = 0L
    private var lastAudioCallbackAt = 0L
    private var textToSpeech: TextToSpeech? = null
    private var speechOutputReady = false
    private var pendingReply: String? = null
    private val audioWatchdog = object : Runnable {
        override fun run() {
            if (!listeningEnabled) return
            if (speechService != null && System.currentTimeMillis() - lastAudioCallbackAt > 15_000L) {
                setStatus("Microphone stream stalled; reconnecting…")
                recover()
                return
            }
            handler.postDelayed(this, 5_000L)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Luma voice commands", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shown while Luma's offline voice commands are enabled"
            })
        }
        startForeground(NOTIFICATION_ID, buildNotification("Starting the offline microphone…"))
        active = this
        initializeSpeechOutput()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_ALWAYS, null -> {
                listeningEnabled = true
                recovering = false
                prepareAndListen()
            }
            ACTION_STOP -> stopSelf()
        }
        return START_STICKY
    }

    private fun buildNotification(status: String): Notification {
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 2, Intent(this, GlobalVoiceService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("Luma offline voice is on")
            .setContentText(status)
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(android.R.drawable.ic_media_pause, "Stop mic", stop)
            .build()
    }

    private fun initializeSpeechOutput() {
        textToSpeech = TextToSpeech(this) { status ->
            handler.post {
                val engine = textToSpeech
                if (status == TextToSpeech.SUCCESS && engine != null) {
                    var language = engine.setLanguage(VoiceLanguage.locale(this@GlobalVoiceService))
                    if (language < TextToSpeech.LANG_AVAILABLE && VoiceLanguage.isHindi(this@GlobalVoiceService)) language = engine.setLanguage(Locale("hi"))
                    if (language < TextToSpeech.LANG_AVAILABLE && !VoiceLanguage.isHindi(this@GlobalVoiceService)) language = engine.setLanguage(Locale.US)
                    speechOutputReady = language >= TextToSpeech.LANG_AVAILABLE
                }
                if (speechOutputReady) pendingReply?.let { pendingReply = null; speak(it) }
                else if (pendingReply != null) {
                    pendingReply = null
                    speechService?.setPause(false)
                    setStatus("Speech voice isn't available on this phone. The answer is on screen.")
                }
            }
        }
        textToSpeech?.setSpeechRate(1.0f)
        textToSpeech?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { }
            override fun onDone(utteranceId: String?) = resumeAfterReply()
            override fun onError(utteranceId: String?) = resumeAfterReply()
            override fun onError(utteranceId: String?, errorCode: Int) = resumeAfterReply()
        })
    }

    private fun speak(text: String) {
        setStatus(text)
        speechService?.setPause(true)
        if (!speechOutputReady) { pendingReply = text; return }
        val result = textToSpeech?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "luma_reply_${System.nanoTime()}")
        if (result == TextToSpeech.ERROR) resumeAfterReply()
    }

    private fun resumeAfterReply() {
        handler.post {
            speechService?.setPause(false)
            if (listeningEnabled) setStatus("Listening continuously — say a command or ask a question")
        }
    }

    private fun setStatus(text: String) {
        val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(NOTIFICATION_ID, buildNotification(text))
        AvatarOverlayService.showStatus(this, text)
    }

    private fun prepareAndListen() {
        if (!listeningEnabled || speechService != null) return
        val readyModel = model
        if (readyModel != null) { startStreaming(readyModel); return }
        setStatus("Preparing the offline voice model…")
        val modelAsset = if (VoiceLanguage.isHindi(this)) HINDI_MODEL_ASSET else ENGLISH_MODEL_ASSET
        StorageService.unpack(this, modelAsset, MODEL_TARGET,
            { loaded ->
                if (!listeningEnabled) { loaded.close(); return@unpack }
                model = loaded
                startStreaming(loaded)
            },
            { error ->
                setStatus("Couldn't prepare offline voice: ${error.message ?: "model error"}")
                listeningEnabled = false
                stopSelf()
            })
    }

    private fun startStreaming(loaded: Model) {
        if (!listeningEnabled) return
        try {
            val recognizer = Recognizer(loaded, SAMPLE_RATE)
            voskRecognizer = recognizer
            val speech = SpeechService(recognizer, SAMPLE_RATE)
            speechService = speech
            val started = speech.startListening(this)
            if (!started) throw IllegalStateException("Vosk microphone stream did not start")
            lastAudioCallbackAt = System.currentTimeMillis()
            handler.removeCallbacks(audioWatchdog)
            handler.postDelayed(audioWatchdog, 5_000L)
            setStatus("Listening continuously — ask a question or give a command")
        } catch (error: Exception) {
            setStatus("Microphone couldn't start: ${error.message ?: "check microphone access"}")
            recover()
        }
    }

    override fun onPartialResult(hypothesis: String?) {
        lastAudioCallbackAt = System.currentTimeMillis()
        val partial = parseText(hypothesis, "partial")
        val now = System.currentTimeMillis()
        if (partial.isNotBlank() && now - lastPartialAt > 1200) {
            lastPartialAt = now
            setStatus("I hear: ${partial.take(48)}")
        }
    }

    /** Vosk emits onResult at the end of each spoken phrase while its audio stream keeps running. */
    override fun onResult(hypothesis: String?) {
        lastAudioCallbackAt = System.currentTimeMillis()
        val spoken = parseText(hypothesis, "text")
        if (spoken.isNotBlank()) handle(spoken)
        else setStatus("Listening continuously — ask a question or give a command")
    }

    override fun onFinalResult(hypothesis: String?) {
        val spoken = parseText(hypothesis, "text")
        if (listeningEnabled && !recovering && spoken.isNotBlank()) handle(spoken)
        if (listeningEnabled) recover()
    }

    override fun onError(exception: Exception?) {
        setStatus("Voice listener paused; restarting…")
        recover()
    }

    override fun onTimeout() {
        if (listeningEnabled) recover()
    }

    private fun parseText(json: String?, key: String): String =
        runCatching { JSONObject(json.orEmpty()).optString(key).trim() }.getOrDefault("")

    private fun handle(spoken: String) {
        val command = IntentParser.parse(spoken)
        if (command.type == CommandType.UNKNOWN) {
            val hindi = VoiceLanguage.isHindi(this)
            if (AIKnowledgeService.isConfigured(this) && ConversationResponder.needsKnowledgeService(this, spoken, hindi)) {
                setStatus(if (hindi) "कुकू जवाब ढूँढ रही है…" else "Kuku is finding an answer…")
                AIKnowledgeService.ask(this, spoken, hindi) { result ->
                    if (!listeningEnabled) return@ask
                    val reply = result.getOrElse { error ->
                        val local = ConversationResponder.answer(this, spoken, hindi)
                        if (hindi) "$local AI सेवा से जुड़ने में समस्या हुई: ${error.message}" else "$local AI service connection failed: ${error.message}"
                    }
                    handler.post { if (listeningEnabled) speak(reply) }
                }
            } else speak(ConversationResponder.answer(this, spoken, hindi))
            return
        }
        if (IntentParser.requiresConfirmation(spoken)) {
            AvatarOverlayService.showConfirmation(this, command)
            speak(if (VoiceLanguage.isHindi(this)) "आगे बढ़ने से पहले कृपया लूमा में इस काम की पुष्टि करें।" else "Please review this command on Luma before I continue.")
            return
        }
        runCommand(command)
    }

    fun runCommand(command: LocalCommand) {
        setStatus("Working on: ${command.original}")
        LumaAccessibilityService.dispatch(command) { ok, message ->
            speak(if (VoiceLanguage.isHindi(this)) {
                if (ok) "ठीक है, काम पूरा हो गया।" else "माफ़ कीजिए, मैं यह काम नहीं कर पाई।"
            } else if (ok) message else "Sorry, I couldn't do that. $message")
        }
    }

    private fun recover() {
        if (!listeningEnabled || recovering) return
        recovering = true
        handler.removeCallbacks(audioWatchdog)
        handler.postDelayed({
            recovering = false
            stopStreaming()
            if (listeningEnabled) prepareAndListen()
        }, 500)
    }

    private fun stopStreaming() {
        val current = speechService
        speechService = null
        if (current != null) runCatching { current.stop(); current.shutdown() }
        runCatching { voskRecognizer?.close() }
        voskRecognizer = null
    }

    override fun onDestroy() {
        listeningEnabled = false
        handler.removeCallbacksAndMessages(null)
        stopStreaming()
        runCatching { model?.close() }
        model = null
        runCatching { textToSpeech?.stop(); textToSpeech?.shutdown() }
        textToSpeech = null
        speechOutputReady = false
        active = null
        AvatarOverlayService.showStatus(this, "Microphone off")
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START_ALWAYS = "com.luma.companion.action.START_ALWAYS_LISTENING"
        const val ACTION_STOP = "com.luma.companion.action.STOP_VOICE"
        private const val CHANNEL = "luma_voice_session"
        private const val NOTIFICATION_ID = 71
        private const val ENGLISH_MODEL_ASSET = "model-en-in"
        private const val HINDI_MODEL_ASSET = "model-hi"
        private const val MODEL_TARGET = "vosk-model"
        private const val SAMPLE_RATE = 16_000f
        @Volatile var active: GlobalVoiceService? = null

        fun start(context: android.content.Context) {
            ContextCompat.startForegroundService(context, Intent(context, GlobalVoiceService::class.java).setAction(ACTION_START_ALWAYS))
        }
        fun requestListen(context: android.content.Context) {
            active?.setStatus("Listening continuously — ask a question or give a command") ?: start(context)
        }
        fun stop(context: android.content.Context) { context.stopService(Intent(context, GlobalVoiceService::class.java)) }
        fun restartWithSelectedLanguage(context: android.content.Context) {
            stop(context)
            Handler(Looper.getMainLooper()).postDelayed({ start(context) }, 400)
        }
    }
}
