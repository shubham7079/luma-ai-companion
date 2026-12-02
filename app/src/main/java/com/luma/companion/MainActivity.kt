package com.luma.companion

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Build
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Waves
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.luma.companion.automation.CommandType
import com.luma.companion.automation.IntentParser
import com.luma.companion.automation.LocalCommand
import com.luma.companion.automation.LumaAccessibilityService
import com.luma.companion.automation.GlobalVoiceService
import com.luma.companion.automation.ConversationResponder
import com.luma.companion.automation.VoiceLanguage
import com.luma.companion.automation.AIKnowledgeService
import com.luma.companion.overlay.AvatarOverlayService
import java.util.Locale

private val Ink = Color(0xFF242435)
private val Muted = Color(0xFF777589)
private val Paper = Color(0xFFF8F6F2)
private val Violet = Color(0xFF6758D8)
private val Lavender = Color(0xFFECE9FF)
private val Coral = Color(0xFFFF866F)
private val Mint = Color(0xFFDDF3E8)
private val CardWhite = Color(0xFFFFFEFC)

class MainActivity : ComponentActivity() {
    private var recognizer: SpeechRecognizer? = null
    private var speechCallback: ((String) -> Unit)? = null
    private var speechOutput: TextToSpeech? = null
    private var speechOutputReady = false
    private var pendingSpokenReply: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = android.graphics.Color.rgb(248, 246, 242)
        window.navigationBarColor = android.graphics.Color.rgb(248, 246, 242)
        window.decorView.systemUiVisibility = android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        speechOutput = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val engine = speechOutput
                var language = engine?.setLanguage(VoiceLanguage.locale(this)) ?: TextToSpeech.LANG_NOT_SUPPORTED
                if (language < TextToSpeech.LANG_AVAILABLE && VoiceLanguage.isHindi(this)) language = engine?.setLanguage(Locale("hi")) ?: TextToSpeech.LANG_NOT_SUPPORTED
                if (language < TextToSpeech.LANG_AVAILABLE && !VoiceLanguage.isHindi(this)) language = engine?.setLanguage(Locale.US) ?: TextToSpeech.LANG_NOT_SUPPORTED
                speechOutputReady = language >= TextToSpeech.LANG_AVAILABLE
                if (speechOutputReady) pendingSpokenReply?.let { pendingSpokenReply = null; speakReply(it) }
            }
        }
        setContent { LumaApp(this) }
    }

    fun speakReply(text: String) {
        if (!speechOutputReady) { pendingSpokenReply = text; return }
        speechOutput?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "luma_assist_${System.nanoTime()}")
    }

    fun setVoiceLanguage(languageCode: String) {
        val locale = if (languageCode.startsWith("hi")) Locale("hi", "IN") else Locale("en", "IN")
        val result = speechOutput?.setLanguage(locale) ?: TextToSpeech.LANG_NOT_SUPPORTED
        speechOutputReady = result >= TextToSpeech.LANG_AVAILABLE
    }

    fun listen(onText: (String) -> Unit, onFailure: (String) -> Unit) {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) { onFailure("Speech recognition isn't available on this device."); return }
        speechCallback = onText
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) { onFailure("I couldn't hear that. Try again in a quiet moment.") }
                override fun onResults(results: Bundle?) {
                    val words = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (words.isNullOrBlank()) onFailure("I didn't catch that. Try again.") else speechCallback?.invoke(words)
                }
                override fun onPartialResults(partialResults: Bundle?) {}
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, VoiceLanguage.selected(this@MainActivity))
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            }
            startListening(intent)
        }
    }

    override fun onDestroy() { recognizer?.destroy(); recognizer = null; speechOutput?.stop(); speechOutput?.shutdown(); speechOutput = null; super.onDestroy() }
}

private enum class Tab(val label: String) { Home("Home"), Automate("Assist"), Avatar("Companion"), Profile("Profile"), Settings("Settings") }

@Composable
private fun LumaApp(activity: MainActivity) {
    var tab by remember { mutableStateOf(Tab.Home) }
    var transcript by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf("Ready when you are") }
    var isListening by remember { mutableStateOf(false) }
    var pendingCommand by remember { mutableStateOf<LocalCommand?>(null) }
    var dialogMessage by remember { mutableStateOf("") }
    var showConfirm by remember { mutableStateOf(false) }
    var overlayOn by remember { mutableStateOf(false) }
    var voiceModeOn by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val context = LocalContext.current
    var voiceLanguage by remember { mutableStateOf(VoiceLanguage.selected(context)) }
    var aiServerUrl by remember { mutableStateOf(AIKnowledgeService.serverUrl(context)) }
    var aiConfigured by remember { mutableStateOf(AIKnowledgeService.isConfigured(context)) }
    fun answerQuestion(question: String, showDialog: Boolean) {
        val hindi = voiceLanguage.startsWith("hi")
        val offlineAnswer = ConversationResponder.answer(context, question, hindi)
        if (!ConversationResponder.needsKnowledgeService(context, question, hindi) || !AIKnowledgeService.isConfigured(context)) {
            feedback = offlineAnswer
            if (showDialog) dialogMessage = offlineAnswer
            activity.speakReply(offlineAnswer)
            return
        }
        feedback = if (hindi) "कुकू जवाब ढूँढ रही है…" else "Kuku is finding an answer…"
        busy = true
        AIKnowledgeService.ask(context, question, hindi) { result ->
            activity.runOnUiThread {
                busy = false
                val reply = result.getOrElse { err -> if (hindi) "$offlineAnswer AI सेवा से जुड़ने में समस्या हुई: ${err.message}" else "$offlineAnswer AI service connection failed: ${err.message}" }
                feedback = reply
                if (showDialog) dialogMessage = reply
                activity.speakReply(reply)
            }
        }
    }
    fun acceptSpeech(words: String) {
        transcript = words
        isListening = false
        feedback = "I heard you"
        if (IntentParser.parse(words).type == CommandType.UNKNOWN) {
            answerQuestion(words, false)
        }
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) { isListening = true; feedback = "Listening…"; activity.listen(::acceptSpeech, { feedback = it; isListening = false }) }
        else feedback = "Microphone access is off. You can still type a command."
    }
    val overlayPermission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { if (Settings.canDrawOverlays(context)) { overlayOn = true; context.startService(Intent(context, AvatarOverlayService::class.java)) } }
    val globalMicPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && Settings.canDrawOverlays(context)) { GlobalVoiceService.start(context); voiceModeOn = true }
        else feedback = "Allow microphone and floating-window access to use cross-app voice."
    }
    val voiceNotificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { GlobalVoiceService.start(context); voiceModeOn = true }
            else globalMicPermission.launch(Manifest.permission.RECORD_AUDIO)
        } else feedback = "Allow notifications so Android can keep Luma’s microphone status and Stop control visible."
    }

    MaterialTheme(colorScheme = lightColorScheme(primary = Violet, onPrimary = Color.White, background = Paper, surface = CardWhite, onSurface = Ink, secondary = Coral)) {
        Scaffold(containerColor = Paper, bottomBar = {
            NavigationBar(containerColor = CardWhite, tonalElevation = 4.dp) {
                Tab.entries.forEach { item ->
                    val icon = when(item) { Tab.Home -> Icons.Default.Home; Tab.Automate -> Icons.Default.Waves; Tab.Avatar -> Icons.Default.SmartToy; Tab.Profile -> Icons.Default.Face; Tab.Settings -> Icons.Default.Tune }
                    NavigationBarItem(selected = tab == item, onClick = { tab = item }, icon = { Icon(icon, null) }, label = { Text(item.label, fontSize = 10.sp) }, colors = NavigationBarItemDefaults.colors(selectedIconColor = Violet, indicatorColor = Lavender, selectedTextColor = Violet, unselectedTextColor = Muted))
                }
            }
        }) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when(tab) {
                    Tab.Home -> HomeScreen(onAssist = { tab = Tab.Automate }, onAvatar = { tab = Tab.Avatar })
                    Tab.Automate -> AssistScreen(transcript, { transcript = it }, feedback, isListening, busy,
                        onMic = { if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) { isListening=true; feedback="Listening…"; activity.listen(::acceptSpeech, { feedback=it; isListening=false }) } else micPermission.launch(Manifest.permission.RECORD_AUDIO) },
                        onRun = { raw ->
                            val command = IntentParser.parse(raw)
                            pendingCommand = command
                            if (command.type == CommandType.UNKNOWN) {
                                answerQuestion(raw, true)
                            } else if (IntentParser.requiresConfirmation(raw)) showConfirm = true else {
                                busy = true
                                dispatchCommand(command) { busy = false; dialogMessage = it }
                            }
                        })
                    Tab.Avatar -> CompanionScreen(overlayOn, voiceModeOn, voiceLanguage, onLanguageChange = { code ->
                        voiceLanguage = code
                        context.getSharedPreferences(VoiceLanguage.PREFS, android.content.Context.MODE_PRIVATE).edit().putString(VoiceLanguage.KEY, code).apply()
                        activity.setVoiceLanguage(code)
                        if (voiceModeOn) GlobalVoiceService.restartWithSelectedLanguage(context)
                    }, onToggle = {
                        if (!overlayOn) {
                            if (Settings.canDrawOverlays(context)) { overlayOn=true; context.startService(Intent(context, AvatarOverlayService::class.java)) }
                            else overlayPermission.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:${context.packageName}")))
                        } else { GlobalVoiceService.stop(context); context.stopService(Intent(context, AvatarOverlayService::class.java)); overlayOn=false; voiceModeOn=false }
                    }, onVoiceToggle = {
                        if (voiceModeOn) { GlobalVoiceService.stop(context); voiceModeOn = false }
                        else if (!Settings.canDrawOverlays(context)) overlayPermission.launch(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:${context.packageName}")))
                        else if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) voiceNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        else if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) globalMicPermission.launch(Manifest.permission.RECORD_AUDIO)
                        else { GlobalVoiceService.start(context); voiceModeOn = true }
                    })
                    Tab.Profile -> KukuProfileScreen()
                    Tab.Settings -> SettingsScreen(aiServerUrl, aiConfigured,
                        onSaveAi = { url, token -> AIKnowledgeService.saveConfig(context, url, token); aiServerUrl = url.trim().trimEnd('/'); aiConfigured = AIKnowledgeService.isConfigured(context) },
                        onClearAi = { AIKnowledgeService.clearToken(context); AIKnowledgeService.saveConfig(context, "", ""); aiServerUrl = ""; aiConfigured = false },
                        onTestAi = { completion -> AIKnowledgeService.testConnection(context) { result -> activity.runOnUiThread { completion(result) } } },
                        onAccessibility = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }, onOverlay = { tab = Tab.Avatar })
                }
            }
        }
        if (showConfirm) AlertDialog(onDismissRequest = { showConfirm=false }, icon = { Icon(Icons.Default.Security, null, tint = Coral) }, title = { Text("Let’s double-check") }, text = { Text("This command could change something important. Luma will wait for your confirmation before acting. Continue?") }, confirmButton = { TextButton(onClick = { showConfirm=false; busy=true; pendingCommand?.let { dispatchCommand(it) { busy=false; dialogMessage=it } } }) { Text("Continue") } }, dismissButton = { TextButton(onClick = { showConfirm=false; pendingCommand=null }) { Text("Cancel") } })
        if (dialogMessage.isNotBlank()) AlertDialog(onDismissRequest = { dialogMessage="" }, title = { Text(if (dialogMessage.startsWith("Done")) "All set" else "A small update") }, text = { Text(dialogMessage.removePrefix("Done: ")) }, confirmButton = { TextButton(onClick = { dialogMessage="" }) { Text("Got it") } })
    }
}

private fun dispatchCommand(command: LocalCommand, done: (String) -> Unit) {
    if (command.type == CommandType.UNKNOWN) { done("Try “scroll down”, “tap Search”, “type …”, or “go back”."); return }
    LumaAccessibilityService.dispatch(command) { ok, message -> done(if (ok) "Done: $message" else message) }
}

@Composable
private fun HomeScreen(onAssist: () -> Unit, onAvatar: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=22.dp)) {
        Spacer(Modifier.height(18.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(15.dp)).background(Violet), Alignment.Center) { Image(painterResource(R.drawable.ic_kuku_logo), contentDescription="Kuku", modifier=Modifier.size(34.dp)) }
            Spacer(Modifier.width(10.dp)); Column(Modifier.weight(1f)) { Text("luma", fontSize=20.sp, fontWeight=FontWeight.Bold, color=Ink); Text("YOUR QUIETLY CAPABLE COMPANION", fontSize=9.sp, letterSpacing=1.1.sp, color=Muted) }
            Box(Modifier.size(38.dp).clip(CircleShape).background(Mint), Alignment.Center) { Text("S", fontWeight=FontWeight.SemiBold, color=Color(0xFF3B775D)) }
        }
        Spacer(Modifier.height(28.dp))
        Text("A little help,\nright when you need it.", fontSize=29.sp, lineHeight=34.sp, fontWeight=FontWeight.Bold, color=Ink)
        Spacer(Modifier.height(8.dp)); Text("Your phone stays yours. Luma acts only when you ask.", fontSize=14.sp, color=Muted)
        Spacer(Modifier.height(22.dp))
        Card(shape=RoundedCornerShape(28.dp), colors=CardDefaults.cardColors(containerColor=Violet), modifier=Modifier.fillMaxWidth().clickable(onClick=onAssist)) {
            Column(Modifier.padding(22.dp)) {
                Row(verticalAlignment=Alignment.CenterVertically) { Icon(Icons.Default.GraphicEq, null, tint=Color(0xFFDAD5FF)); Spacer(Modifier.width(8.dp)); Text("YOUR ASSISTANT", color=Color(0xFFDAD5FF), fontSize=11.sp, letterSpacing=1.2.sp, fontWeight=FontWeight.SemiBold) }
                Spacer(Modifier.height(12.dp)); Text("What can I do\nfor you today?", color=Color.White, fontWeight=FontWeight.Bold, fontSize=23.sp, lineHeight=28.sp)
                Spacer(Modifier.height(18.dp)); Row(verticalAlignment=Alignment.CenterVertically) { Box(Modifier.size(48.dp).clip(CircleShape).background(Color.White), Alignment.Center) { Icon(Icons.Default.Mic, null, tint=Violet) }; Spacer(Modifier.width(12.dp)); Text("Open assistant", color=Color.White, fontWeight=FontWeight.Medium); Spacer(Modifier.weight(1f)); Icon(Icons.Default.PlayArrow, null, tint=Color.White) }
            }
        }
        Spacer(Modifier.height(24.dp)); Text("A GOOD PLACE TO START", fontSize=10.sp, letterSpacing=1.1.sp, fontWeight=FontWeight.Bold, color=Muted)
        Spacer(Modifier.height(10.dp)); Row(horizontalArrangement=Arrangement.spacedBy(9.dp)) { Suggestion("Scroll down", onAssist); Suggestion("Tap Search", onAssist) }
        Spacer(Modifier.height(22.dp)); Card(shape=RoundedCornerShape(24.dp), colors=CardDefaults.cardColors(containerColor=CardWhite), modifier=Modifier.fillMaxWidth().clickable(onClick=onAvatar)) {
            Row(Modifier.padding(16.dp), verticalAlignment=Alignment.CenterVertically) { AvatarPortrait(Modifier.size(62.dp)); Spacer(Modifier.width(14.dp)); Column(Modifier.weight(1f)) { Text("Meet your companion", fontWeight=FontWeight.SemiBold, color=Ink); Text("A tiny friend for the edges of your screen", color=Muted, fontSize=12.sp) }; Icon(Icons.Default.AutoAwesome, null, tint=Violet) }
        }
        Spacer(Modifier.height(18.dp)); PrivacyNote(); Spacer(Modifier.height(20.dp))
    }
}

@Composable
private fun Suggestion(text: String, onClick: () -> Unit) { Surface(shape=RoundedCornerShape(50), color=CardWhite, modifier=Modifier.clickable(onClick=onClick)) { Text(text, Modifier.padding(horizontal=15.dp, vertical=10.dp), color=Violet, fontSize=12.sp, fontWeight=FontWeight.Medium) } }

@Composable
private fun AssistScreen(transcript: String, onTranscript: (String)->Unit, feedback: String, listening: Boolean, busy: Boolean, onMic: ()->Unit, onRun: (String)->Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=22.dp)) {
        Spacer(Modifier.height(24.dp)); Text("Your assistant", fontSize=27.sp, fontWeight=FontWeight.Bold, color=Ink); Text("Speak naturally. You stay in control.", color=Muted, modifier=Modifier.padding(top=5.dp))
        Spacer(Modifier.height(24.dp)); Card(shape=RoundedCornerShape(28.dp), colors=CardDefaults.cardColors(containerColor=CardWhite)) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment=Alignment.CenterHorizontally) {
                Box(Modifier.size(184.dp).clip(CircleShape).background(if (listening) Lavender else Color(0xFFF0EEF8)), Alignment.Center) {
                    val transition = rememberInfiniteTransition(label="pulse")
                    val scale by transition.animateFloat(initialValue=0.94f,targetValue=1.08f,animationSpec=infiniteRepeatable(tween(950, easing=FastOutSlowInEasing), RepeatMode.Reverse),label="pulse-scale")
                    Canvas(Modifier.size(if (listening) (90*scale).dp else 90.dp)) { drawCircle(Violet.copy(alpha=0.12f)); drawCircle(Violet, radius=size.minDimension*0.34f); drawCircle(Color.White, radius=size.minDimension*0.12f); for(i in 0..4) drawLine(Color.White.copy(alpha=.7f), Offset(size.width*.32f+i*10,size.height*.48f), Offset(size.width*.32f+i*10,size.height*.52f), 2.dp.toPx(), StrokeCap.Round) }
                    Icon(if (listening) Icons.Default.GraphicEq else Icons.Default.Mic, null, tint=Color.White, modifier=Modifier.size(29.dp))
                }
                Spacer(Modifier.height(14.dp)); Text(if(listening) "I'm listening" else feedback, fontWeight=FontWeight.SemiBold, color=Ink); Text("Android speech service · Offline support depends on your device", fontSize=11.sp, color=Muted, modifier=Modifier.padding(top=4.dp))
                Spacer(Modifier.height(18.dp)); Button(onClick=onMic, shape=RoundedCornerShape(16.dp), colors=ButtonDefaults.buttonColors(containerColor=Violet), modifier=Modifier.fillMaxWidth().height(52.dp)) { Icon(if(listening) Icons.Default.MicOff else Icons.Default.Mic, null); Spacer(Modifier.width(8.dp)); Text(if(listening) "Listening…" else "Speak a command", fontWeight=FontWeight.SemiBold) }
                Spacer(Modifier.height(18.dp)); OutlinedTextField(value=transcript,onValueChange=onTranscript,modifier=Modifier.fillMaxWidth(),label={Text("Or type a command")},placeholder={Text("e.g. scroll down")},shape=RoundedCornerShape(16.dp),singleLine=true)
                Spacer(Modifier.height(10.dp)); Button(onClick={onRun(transcript)}, enabled=transcript.isNotBlank()&&!busy, shape=RoundedCornerShape(16.dp), colors=ButtonDefaults.buttonColors(containerColor=Ink), modifier=Modifier.fillMaxWidth().height(50.dp)) { Text(if(busy) "Working…" else "Review and run", fontWeight=FontWeight.SemiBold) }
            }
        }
        Spacer(Modifier.height(20.dp)); Text("TRY ASKING", fontSize=10.sp, letterSpacing=1.1.sp, color=Muted, fontWeight=FontWeight.Bold); Spacer(Modifier.height(10.dp)); Suggestion("Scroll down", onClick={onTranscript("scroll down")}); Spacer(Modifier.height(8.dp)); Suggestion("Tap Search", onClick={onTranscript("tap Search")}); Spacer(Modifier.height(20.dp)); PrivacyNote()
    }
}

@Composable
private fun CompanionScreen(isOn: Boolean, voiceModeOn: Boolean, voiceLanguage: String, onLanguageChange: (String)->Unit, onToggle: ()->Unit, onVoiceToggle: ()->Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=22.dp)) {
        Spacer(Modifier.height(24.dp)); Text("Your companion", fontSize=27.sp, fontWeight=FontWeight.Bold, color=Ink); Text("A gentle little presence, wherever you go.", color=Muted, modifier=Modifier.padding(top=5.dp))
        Spacer(Modifier.height(18.dp)); Card(shape=RoundedCornerShape(30.dp), colors=CardDefaults.cardColors(containerColor=Color(0xFFEDE9FF)), modifier=Modifier.fillMaxWidth().height(250.dp)) {
            Box(Modifier.fillMaxSize()) {
                Canvas(Modifier.fillMaxSize()) { val w=size.width; val h=size.height; drawCircle(Color.White.copy(alpha=.42f), radius=w*.34f, center=Offset(w*.5f,h*.48f)); drawRoundRect(Color(0xFFD3C9C0),topLeft=Offset(w*.09f,h*.72f),size=Size(w*.82f,h*.18f),cornerRadius=androidx.compose.ui.geometry.CornerRadius(28f)); drawRoundRect(Color(0xFFF8F6F2),topLeft=Offset(w*.12f,h*.68f),size=Size(w*.76f,h*.15f),cornerRadius=androidx.compose.ui.geometry.CornerRadius(24f)) }
                AvatarPortrait(Modifier.align(Alignment.Center).size(134.dp))
                Surface(Modifier.align(Alignment.TopStart).padding(16.dp),shape=RoundedCornerShape(50),color=Color.White.copy(alpha=.8f)) { Text(if(isOn) "ON YOUR SCREEN" else "READY WHEN YOU ARE", Modifier.padding(horizontal=12.dp,vertical=8.dp),fontSize=9.sp,letterSpacing=.8.sp,fontWeight=FontWeight.Bold,color=Violet) }
            }
        }
        Spacer(Modifier.height(18.dp)); Card(shape=RoundedCornerShape(24.dp), colors=CardDefaults.cardColors(containerColor=CardWhite)) {
            Column(Modifier.padding(18.dp)) { Text("Make yourself at home", fontWeight=FontWeight.Bold, fontSize=17.sp); Text("Luma stays as a small floating avatar. Tap it to open the controls.", color=Muted, fontSize=13.sp, lineHeight=19.sp, modifier=Modifier.padding(top=6.dp)); Spacer(Modifier.height(14.dp)); Text("VOICE LANGUAGE", fontSize=10.sp, letterSpacing=1.sp, fontWeight=FontWeight.Bold, color=Muted); Spacer(Modifier.height(6.dp)); Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) { FilterChip(selected=voiceLanguage.startsWith("en"), onClick={onLanguageChange(VoiceLanguage.ENGLISH)}, label={Text("English")}); FilterChip(selected=voiceLanguage.startsWith("hi"), onClick={onLanguageChange(VoiceLanguage.HINDI)}, label={Text("हिन्दी")}) }; Text(if(voiceLanguage.startsWith("hi")) "हिन्दी में बोलें — Kuku हिंदी में सुनेगी और जवाब देगी।" else "Choose how Kuku listens and replies. Change it any time.", color=Muted, fontSize=11.sp, lineHeight=16.sp); Spacer(Modifier.height(8.dp)); Button(onClick=onToggle, modifier=Modifier.fillMaxWidth().height(50.dp), shape=RoundedCornerShape(16.dp), colors=ButtonDefaults.buttonColors(containerColor=if(isOn) Ink else Violet)) { Icon(if(isOn) Icons.Default.Pause else Icons.Default.PlayArrow,null); Spacer(Modifier.width(8.dp)); Text(if(isOn) "Pause companion" else "Bring Luma to my screen") }; Spacer(Modifier.height(8.dp)); Button(onClick=onVoiceToggle, modifier=Modifier.fillMaxWidth().height(50.dp), shape=RoundedCornerShape(16.dp), colors=ButtonDefaults.buttonColors(containerColor=if(voiceModeOn) Color(0xFF3F7C5B) else Violet)) { Icon(if(voiceModeOn) Icons.Default.MicOff else Icons.Default.Mic,null); Spacer(Modifier.width(8.dp)); Text(if(voiceModeOn) "Turn off microphone" else "Always listen for commands") }; Text("When enabled, just say a command—no wake phrase needed. Speech is recognized on this phone; the persistent microphone notification stays visible. Tap Stop mic there to turn listening off. Continuous offline recognition uses extra storage, memory, and battery.", color=Muted, fontSize=11.sp, lineHeight=16.sp, modifier=Modifier.padding(top=9.dp)) }
        }
        Spacer(Modifier.height(18.dp)); PrivacyNote(); Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun AvatarPortrait(modifier: Modifier=Modifier) {
    Canvas(modifier) {
        val c=Offset(size.width/2,size.height*.47f); val unit=size.minDimension
        drawCircle(Color(0xFF6558D8),unit*.38f,c)
        drawCircle(Color(0xFFFFDCCB),unit*.295f,Offset(c.x,c.y-unit*.035f))
        drawCircle(Color(0xFF423B59),unit*.032f,Offset(c.x-unit*.105f,c.y-unit*.045f)); drawCircle(Color(0xFF423B59),unit*.032f,Offset(c.x+unit*.105f,c.y-unit*.045f))
        drawCircle(Color(0xFFFFA3A1),unit*.045f,Offset(c.x-unit*.19f,c.y+unit*.035f)); drawCircle(Color(0xFFFFA3A1),unit*.045f,Offset(c.x+unit*.19f,c.y+unit*.035f))
        drawArc(Color(0xFFB8586A),20f,140f,false,Offset(c.x-unit*.06f,c.y+unit*.015f),Size(unit*.12f,unit*.09f),style=Stroke(width=unit*.015f,cap=StrokeCap.Round))
        drawRoundRect(Color(0xFF6558D8),Offset(c.x-unit*.25f,c.y+unit*.22f),Size(unit*.5f,unit*.28f),androidx.compose.ui.geometry.CornerRadius(unit*.12f))
        drawCircle(Color(0xFFFFDCCB),unit*.075f,Offset(c.x-unit*.18f,c.y+unit*.46f)); drawCircle(Color(0xFFFFDCCB),unit*.075f,Offset(c.x+unit*.18f,c.y+unit*.46f))
    }
}

@Composable
private fun KukuProfileScreen() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=22.dp)) {
        Spacer(Modifier.height(24.dp))
        Text("Kuku’s little profile", fontSize=27.sp, fontWeight=FontWeight.Bold, color=Ink)
        Text("Your friendly helper inside Luma", color=Muted, modifier=Modifier.padding(top=5.dp))
        Spacer(Modifier.height(18.dp))
        Card(shape=RoundedCornerShape(30.dp), colors=CardDefaults.cardColors(containerColor=Lavender), modifier=Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment=Alignment.CenterHorizontally) {
                Box(Modifier.size(142.dp).clip(CircleShape).background(Color.White.copy(alpha=.72f)), Alignment.Center) {
                    AvatarPortrait(Modifier.size(128.dp))
                    Text("✦", Modifier.align(Alignment.TopEnd).padding(12.dp), color=Coral, fontSize=22.sp)
                }
                Spacer(Modifier.height(12.dp))
                Text("Kuku", fontSize=25.sp, fontWeight=FontWeight.Bold, color=Ink)
                Text("Luma’s pocket-sized phone helper", fontSize=13.sp, color=Muted)
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    ProfileTrait("gentle")
                    ProfileTrait("curious")
                    ProfileTrait("helpful")
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        Card(shape=RoundedCornerShape(22.dp), colors=CardDefaults.cardColors(containerColor=CardWhite)) {
            Column(Modifier.padding(17.dp)) {
                Text("How to call me", fontSize=16.sp, fontWeight=FontWeight.SemiBold, color=Ink)
                Text("Turn on always-listening in Companion, then say an instruction directly. Kuku recognizes speech offline on your phone.", fontSize=13.sp, lineHeight=19.sp, color=Muted, modifier=Modifier.padding(top=5.dp))
                Spacer(Modifier.height(10.dp))
                Surface(shape=RoundedCornerShape(15.dp), color=Mint) { Text("“Scroll down” · “Open Camera” · “Go home”", Modifier.fillMaxWidth().padding(12.dp), color=Color(0xFF34664D), fontSize=13.sp, fontWeight=FontWeight.Medium) }
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(shape=RoundedCornerShape(22.dp), colors=CardDefaults.cardColors(containerColor=Mint)) {
            Column(Modifier.padding(17.dp)) {
                Text("You can ask me questions, too", fontSize=16.sp, fontWeight=FontWeight.SemiBold, color=Ink)
                Text("Ask for the time, date, battery level, or a simple calculation. Kuku speaks the answer aloud. Open-ended AI answers need an AI service, which isn't connected yet.", fontSize=13.sp, lineHeight=19.sp, color=Muted, modifier=Modifier.padding(top=5.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(shape=RoundedCornerShape(22.dp), colors=CardDefaults.cardColors(containerColor=CardWhite)) {
            Column(Modifier.padding(17.dp)) {
                Text("Things I can help with", fontSize=16.sp, fontWeight=FontWeight.SemiBold, color=Ink)
                Text("Navigate, find controls, and enter text in supported apps.", fontSize=13.sp, color=Muted, modifier=Modifier.padding(top=5.dp, bottom=9.dp))
                Text("• Go home, back, or switch to recent apps\n• Open notifications or Quick Settings\n• Scroll, swipe, tap, or long-press labeled controls\n• Open an installed app or type in a field\n• Take a screenshot or open the camera\n• Call a contact or prepare a text message\n• Delete the selected photo or file after confirmation", fontSize=12.sp, color=Ink, lineHeight=19.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        Card(shape=RoundedCornerShape(22.dp), colors=CardDefaults.cardColors(containerColor=Color(0xFFFFF0E9))) {
            Column(Modifier.padding(17.dp)) {
                Text("I can follow little speech slips", fontSize=15.sp, fontWeight=FontWeight.SemiBold, color=Ink)
                Text("I can correct small mistakes in command words, like “scrll dwon” → “scroll down”. I leave text you ask me to type as you said it.", fontSize=12.sp, lineHeight=18.sp, color=Muted, modifier=Modifier.padding(top=5.dp))
            }
        }
        Spacer(Modifier.height(22.dp))
    }
}

@Composable
private fun ProfileTrait(label: String) {
    Surface(shape=RoundedCornerShape(50), color=Color.White.copy(alpha=.8f)) {
        Text(label, Modifier.padding(horizontal=12.dp, vertical=7.dp), fontSize=11.sp, color=Violet, fontWeight=FontWeight.SemiBold)
    }
}

@Composable
private fun SettingsScreen(aiServerUrl: String, aiConfigured: Boolean, onSaveAi: (String, String)->Unit, onClearAi: ()->Unit, onTestAi: ((Result<String>)->Unit)->Unit, onAccessibility: ()->Unit, onOverlay: ()->Unit) {
    var backendUrl by remember { mutableStateOf(aiServerUrl) }
    var backendToken by remember { mutableStateOf("") }
    var aiStatus by remember { mutableStateOf(if (aiConfigured) "Backend details saved on this phone." else "Connect a private Luma backend to answer general questions.") }
    var checkingAi by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal=22.dp)) {
        Spacer(Modifier.height(24.dp)); Text("Your settings", fontSize=27.sp, fontWeight=FontWeight.Bold, color=Ink); Text("You choose what Luma can do.", color=Muted, modifier=Modifier.padding(top=5.dp))
        Spacer(Modifier.height(20.dp)); Text("AI KNOWLEDGE", fontSize=10.sp, letterSpacing=1.1.sp, fontWeight=FontWeight.Bold, color=Muted)
        Spacer(Modifier.height(9.dp)); Card(shape=RoundedCornerShape(24.dp), colors=CardDefaults.cardColors(containerColor=CardWhite), modifier=Modifier.fillMaxWidth()) {
            Column(Modifier.padding(17.dp)) {
                Text("Connect Kuku to AI", fontSize=17.sp, fontWeight=FontWeight.Bold, color=Ink)
                Text("Enter your Luma backend URL and its access token. OpenAI credentials stay on that server, not in this app.", color=Muted, fontSize=12.sp, lineHeight=17.sp, modifier=Modifier.padding(top=5.dp))
                OutlinedTextField(value=backendUrl, onValueChange={backendUrl=it}, modifier=Modifier.fillMaxWidth().padding(top=8.dp), singleLine=true, label={Text("Backend URL")}, placeholder={Text("https://your-server.example")}, shape=RoundedCornerShape(14.dp))
                OutlinedTextField(value=backendToken, onValueChange={backendToken=it}, modifier=Modifier.fillMaxWidth().padding(top=8.dp), singleLine=true, visualTransformation=PasswordVisualTransformation(), label={Text(if(aiConfigured) "Access token (saved; leave blank to keep)" else "Backend access token")}, shape=RoundedCornerShape(14.dp))
                Text("Create an OpenAI API key on the OpenAI platform, then configure OPENAI_API_KEY on your backend. API use may incur charges.", color=Muted, fontSize=11.sp, lineHeight=16.sp, modifier=Modifier.padding(top=8.dp))
                Spacer(Modifier.height(11.dp)); Button(onClick={ if(backendUrl.isBlank()) aiStatus="Enter your backend URL first." else if(backendToken.isBlank()&&!aiConfigured) aiStatus="Enter the backend access token from your server terminal." else { onSaveAi(backendUrl, backendToken); backendToken=""; aiStatus="Backend settings saved securely on this phone." } }, modifier=Modifier.fillMaxWidth(), shape=RoundedCornerShape(15.dp), colors=ButtonDefaults.buttonColors(containerColor=Violet)) { Text("Save connection") }
                Spacer(Modifier.height(7.dp)); OutlinedButton(onClick={ checkingAi=true; onTestAi { result -> checkingAi=false; aiStatus=result.getOrElse { it.message ?: "Connection failed." } } }, enabled=aiConfigured&&!checkingAi, modifier=Modifier.fillMaxWidth(), shape=RoundedCornerShape(15.dp)) { Text(if(checkingAi) "Checking…" else "Test backend connection") }
                if(aiConfigured) TextButton(onClick={ onClearAi(); backendUrl=""; backendToken=""; aiStatus="AI connection removed." }, modifier=Modifier.align(Alignment.End)) { Text("Remove saved token", color=Muted) }
                Text(aiStatus, color=if(aiConfigured && aiStatus.startsWith("Connected")) Color(0xFF3F7C5B) else Muted, fontSize=11.sp, lineHeight=16.sp, modifier=Modifier.padding(top=4.dp))
            }
        }
        Spacer(Modifier.height(20.dp)); SettingsRow(Icons.Default.Security,"Screen actions","Accessibility access is always optional",onAccessibility); Spacer(Modifier.height(10.dp)); SettingsRow(Icons.Default.SmartToy,"Screen companion","Overlay access is always optional",onOverlay)
        Spacer(Modifier.height(22.dp)); Text("YOUR PRIVACY, IN PLAIN WORDS", fontSize=10.sp, letterSpacing=1.1.sp, fontWeight=FontWeight.Bold, color=Muted); Spacer(Modifier.height(10.dp));
        Card(shape=RoundedCornerShape(24.dp), colors=CardDefaults.cardColors(containerColor=CardWhite)) { Column(Modifier.padding(18.dp)) { PrivacyBullet("Screen text is read only while carrying out a command."); PrivacyBullet("Luma keeps no command history on disk."); PrivacyBullet("High impact commands always pause for your confirmation."); PrivacyBullet("Phone actions stay local; general questions go to your configured AI backend.") } }
        Spacer(Modifier.height(22.dp)); Text("ABOUT LUMA", fontSize=10.sp, letterSpacing=1.1.sp, fontWeight=FontWeight.Bold, color=Muted); Spacer(Modifier.height(9.dp)); Text("Version 0.1.0 · Local-first preview", color=Muted, fontSize=12.sp); Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SettingsRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title:String, subtitle:String, onClick:()->Unit) {
    Card(onClick=onClick, shape=RoundedCornerShape(21.dp), colors=CardDefaults.cardColors(containerColor=CardWhite)) { Row(Modifier.fillMaxWidth().padding(16.dp),verticalAlignment=Alignment.CenterVertically) { Box(Modifier.size(42.dp).clip(RoundedCornerShape(14.dp)).background(Lavender),Alignment.Center) { Icon(icon,null,tint=Violet) }; Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)) { Text(title,fontWeight=FontWeight.SemiBold); Text(subtitle,color=Muted,fontSize=11.sp) }; Text("›",fontSize=25.sp,color=Muted) } }
}
@Composable private fun PrivacyBullet(text:String) { Row(Modifier.padding(vertical=7.dp),verticalAlignment=Alignment.Top) { Icon(Icons.Default.CheckCircle,null,tint=Color(0xFF4E9B76),modifier=Modifier.size(17.dp)); Spacer(Modifier.width(10.dp)); Text(text,fontSize=13.sp,color=Ink,lineHeight=18.sp) } }
@Composable private fun PrivacyNote() { Surface(shape=RoundedCornerShape(16.dp),color=Mint) { Row(Modifier.fillMaxWidth().padding(13.dp),verticalAlignment=Alignment.CenterVertically) { Icon(Icons.Default.Security,null,tint=Color(0xFF438261),modifier=Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Private by design · Screen text stays in memory",fontSize=11.sp,color=Color(0xFF34664D),fontWeight=FontWeight.Medium) } } }
