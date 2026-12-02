package com.luma.companion.automation

import android.content.Context
import android.os.BatteryManager
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Small offline answers for everyday questions when no external AI service is connected. */
object ConversationResponder {
    fun needsKnowledgeService(context: Context, question: String, hindi: Boolean): Boolean {
        val answer = answer(context, question, hindi)
        return answer.startsWith("I heard you ask:") || answer.startsWith("मैंने सुना:")
    }

    fun answer(context: Context, question: String, hindi: Boolean = false): String {
        if (hindi) return answerHindi(context, question)
        val text = question.lowercase(Locale.ROOT).replace("what's", "what is").replace("today's", "today")
            .replace(Regex("[^\\p{L}\\p{N}+*/.\\-\\s]"), " ").replace(Regex("\\s+"), " ").trim()
        return when {
            text.matches(Regex("^(hi|hello|hey|good morning|good afternoon|good evening)( kuku)?$")) -> "Hi! I'm Kuku. You can ask me a quick question or tell me what to do on your phone."
            text.contains("how are you") -> "I'm here and ready to help. What would you like me to do?"
            text.contains("who are you") || text.contains("your name") -> "I'm Kuku, the voice helper inside Luma. I can answer a few everyday questions and help control your phone."
            text.contains("what can you do") || text == "help" -> "I can navigate your phone, open apps, tap controls, type text, take a photo, and answer questions about time, date, battery, and simple math."
            text.contains("what time") || text.contains("time is it") || text == "time" -> "It is ${LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))}."
            text.contains("what date") || (text.contains("today") && text.contains("date")) || text == "date" || text.contains("what day") ->
                "Today is ${LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.ENGLISH))}."
            text.contains("battery") -> {
                val battery = context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
                if (battery in 0..100) "Your battery is at $battery percent." else "I can't read the battery level on this phone."
            }
            text.contains("capital of india") -> "The capital of India is New Delhi."
            text.contains("capital of france") -> "The capital of France is Paris."
            text.contains("weather") -> "I don't have a weather service connected, so I can't check the current forecast."
            calculate(text) != null -> calculate(text)!!
            else -> "I heard you ask: $question. Connect an AI backend in Settings to answer general questions."
        }
    }

    private fun answerHindi(context: Context, question: String): String {
        val text = question.lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}+*/.\\-\\s]"), " ").replace(Regex("\\s+"), " ").trim()
        val hello = listOf("नमस्ते", "नमस्कार", "हेलो", "हाय", "हाय कुकू", "हेलो कुकू")
        return when {
            text in hello || text.startsWith("नमस्ते") -> "नमस्ते! मैं कुकू हूँ। आप मुझसे सवाल पूछ सकते हैं या फ़ोन पर कोई काम करने को कह सकते हैं।"
            text.contains("कैसे हो") || text.contains("कैसी हो") || text.contains("कैसे हैं") -> "मैं ठीक हूँ और आपकी मदद के लिए तैयार हूँ। बताइए, क्या करना है?"
            text.contains("तुम कौन") || text.contains("आप कौन") || text.contains("नाम क्या") -> "मैं कुकू हूँ, लूमा की आवाज़ सहायक। मैं कुछ रोज़मर्रा के सवालों के जवाब दे सकती हूँ और फ़ोन चलाने में मदद कर सकती हूँ।"
            text.contains("क्या कर सकती") || text.contains("क्या कर सकते") || text == "मदद" || text == "help" -> "मैं ऐप खोल सकती हूँ, स्क्रीन पर वापस जा सकती हूँ, स्क्रॉल कर सकती हूँ, स्क्रीनशॉट ले सकती हूँ और समय, तारीख़, बैटरी या आसान गणित बता सकती हूँ।"
            text.contains("समय") || text.contains("कितने बजे") -> "अभी ${LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a", Locale("hi", "IN")))} बजे हैं।"
            text.contains("तारीख") || text.contains("आज कौन सा दिन") || text.contains("आज कौनसा दिन") -> "आज ${LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("hi", "IN")))} है।"
            text.contains("बैटरी") -> {
                val battery = context.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
                if (battery in 0..100) "आपके फ़ोन की बैटरी $battery प्रतिशत है।" else "मैं इस फ़ोन की बैटरी नहीं पढ़ पा रही हूँ।"
            }
            text.contains("भारत की राजधानी") || text.contains("इंडिया की राजधानी") -> "भारत की राजधानी नई दिल्ली है।"
            text.contains("मौसम") -> "मौसम की जानकारी की सेवा अभी जुड़ी नहीं है, इसलिए मैं ताज़ा मौसम नहीं बता सकती।"
            else -> "मैंने सुना: $question। सामान्य सवालों के जवाब के लिए Settings में AI backend जोड़ें।"
        }
    }

    private fun calculate(text: String): String? {
        val match = Regex("(?:what is|calculate|compute|how much is)?\\s*(-?\\d+(?:\\.\\d+)?)\\s*(plus|added to|minus|subtract|times|multiplied by|divided by|over|[+*/x-])\\s*(-?\\d+(?:\\.\\d+)?)\\s*=?\\s*\\??")
            .matchEntire(text) ?: return null
        val left = match.groupValues[1].toDoubleOrNull() ?: return null
        val right = match.groupValues[3].toDoubleOrNull() ?: return null
        val result = when (match.groupValues[2]) {
            "plus", "added to", "+" -> left + right
            "minus", "subtract", "-" -> left - right
            "times", "multiplied by", "x", "*" -> left * right
            "divided by", "over", "/" -> if (right == 0.0) return "You can't divide by zero." else left / right
            else -> return null
        }
        val formatted = if (result % 1.0 == 0.0) result.toLong().toString() else "%.2f".format(Locale.US, result).trimEnd('0').trimEnd('.')
        return "The answer is $formatted."
    }
}
