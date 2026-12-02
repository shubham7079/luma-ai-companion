package com.luma.companion.automation

enum class CommandType {
    SCROLL_DOWN, SCROLL_UP, BACK, HOME, RECENTS, NOTIFICATIONS, QUICK_SETTINGS, SCREENSHOT,
    TAP_TEXT, LONG_PRESS_TEXT, SWIPE_LEFT, SWIPE_RIGHT, SWIPE_UP, SWIPE_DOWN,
    TYPE_TEXT, OPEN_APP, CALL, SEND_MESSAGE, TAKE_PHOTO, DELETE_SELECTED, UNKNOWN
}

data class LocalCommand(val type: CommandType, val argument: String = "", val original: String = "", val detail: String = "")

object IntentParser {
    private val dangerous = listOf("pay", "payment", "transfer", "send money", "delete", "remove permanently", "reset password", "purchase", "buy", "subscribe", "send message", "send text", "text to ", "call ", "phone ")
    fun requiresConfirmation(text: String) = dangerous.any { text.lowercase().contains(it) } ||
        parse(text).type in setOf(CommandType.CALL, CommandType.SEND_MESSAGE, CommandType.DELETE_SELECTED)

    private val fillers = setOf("please", "could", "would", "can", "you", "kuku", "hello", "hey", "just", "kindly", "the", "i", "need", "want", "to", "do", "that", "for", "me", "now")
    private fun clean(raw: String) = raw.lowercase()
        .replace(Regex("[^\\p{L}\\p{N}\\s']"), " ")
        .replace(Regex("\\s+"), " ").trim()
        .split(' ').dropWhile { it in fillers }.joinToString(" ")

    fun parse(raw: String): LocalCommand {
        val original = raw.trim()
        val text = clean(original)
        val hindi = text
        if (hindi.contains("नीचे स्क्रॉल") || hindi.contains("नीचे करो") || hindi.contains("नीचे जाओ")) return LocalCommand(CommandType.SCROLL_DOWN, original = original)
        if (hindi.contains("ऊपर स्क्रॉल") || hindi.contains("ऊपर करो") || hindi.contains("ऊपर जाओ")) return LocalCommand(CommandType.SCROLL_UP, original = original)
        if (hindi.contains("वापस जाओ") || hindi == "वापस" || hindi.contains("बैक करो")) return LocalCommand(CommandType.BACK, original = original)
        if (hindi.contains("होम स्क्रीन") || hindi.contains("होम पर जाओ")) return LocalCommand(CommandType.HOME, original = original)
        if (hindi.contains("स्क्रीनशॉट") || hindi.contains("स्क्रीन शॉट")) return LocalCommand(CommandType.SCREENSHOT, original = original)
        if (hindi.contains("कैमरा खोल") || hindi.contains("फोटो खींच") || hindi.contains("तस्वीर लो")) return LocalCommand(CommandType.TAKE_PHOTO, original = original)
        Regex("(?:ऐप खोलो|खोलो)\\s+(.+)").find(hindi)?.let { return LocalCommand(CommandType.OPEN_APP, it.groupValues[1], original) }
        Regex("(?:कॉल करो|फोन करो|फ़ोन करो)\\s+(.+)").find(hindi)?.let { return LocalCommand(CommandType.CALL, it.groupValues[1], original) }
        if (hindi.contains("नोटिफिकेशन")) return LocalCommand(CommandType.NOTIFICATIONS, original = original)
        if (hindi.contains("क्विक सेटिंग") || hindi.contains("त्वरित सेटिंग")) return LocalCommand(CommandType.QUICK_SETTINGS, original = original)
        val words = text.split(' ').filter(String::isNotBlank)
        if (words.isEmpty()) return unknown(original)
        val verb = words.first()
        val second = words.getOrNull(1).orEmpty()
        val targetWords = words.drop(1).dropWhile { it in setOf("on", "the", "at") }.dropLastWhile { it == "app" }
        val target = targetWords.joinToString(" ").takeIf { it.isNotBlank() }
        fun near(word: String, candidate: String) = word == candidate || distance(word, candidate) <= (if (candidate.length <= 4) 1 else 2) || swappedPair(word, candidate)
        fun fuzzy(word: String, options: List<String>): String? = options.firstOrNull { near(word, it) }
        fun hasPhrase(vararg choices: String): Boolean = choices.any { phrase ->
            val phraseWords = phrase.split(' ')
            val start = words.take(phraseWords.size)
            start.size == phraseWords.size && phraseWords.zip(start).all { (a, b) -> near(b, a) }
        }
        fun result(type: CommandType, arg: String = "") = LocalCommand(type, arg.trim(), original)
        val messagePattern = Regex("^\\s*(?:(?:please|hello|hey|kuku)\\s+)*(?:send\\s+(?:a\\s+)?(?:message|text|sms)\\s+to|text\\s+(?:to\\s+)?)(.+?)(?:\\s+(?:saying|and say|that says|message says)\\s+(.+))?\\s*[.!?]*$", RegexOption.IGNORE_CASE)
        messagePattern.matchEntire(original)?.let { match ->
            val recipient = match.groupValues[1].trim()
            val body = match.groupValues[2].trim()
            if (recipient.isNotBlank()) return LocalCommand(CommandType.SEND_MESSAGE, recipient, original, body)
        }
        Regex("^\\s*(?:please\\s+)?(?:call|phone)\\s+(.+?)\\s*[.!?]*$", RegexOption.IGNORE_CASE).matchEntire(original)?.let {
            return result(CommandType.CALL, it.groupValues[1])
        }
        if (hasPhrase("take photo", "take a photo", "take picture", "take a picture", "click photo", "click a photo", "open camera", "launch camera")) return result(CommandType.TAKE_PHOTO)
        if ((fuzzy(verb, listOf("delete", "remove")) != null) && words.drop(1).any { it in setOf("selected", "this", "photo", "picture", "file", "document", "image") }) return result(CommandType.DELETE_SELECTED)
        val direction = fuzzy(second, listOf("down", "up", "left", "right"))
        val motion = fuzzy(verb, listOf("scroll", "swipe", "page"))
        if (motion != null && direction != null) return when {
            motion == "swipe" && direction == "down" -> result(CommandType.SWIPE_DOWN)
            motion == "swipe" && direction == "up" -> result(CommandType.SWIPE_UP)
            motion == "swipe" && direction == "left" -> result(CommandType.SWIPE_LEFT)
            motion == "swipe" && direction == "right" -> result(CommandType.SWIPE_RIGHT)
            direction == "down" -> result(CommandType.SCROLL_DOWN)
            direction == "up" -> result(CommandType.SCROLL_UP)
            direction == "left" -> result(CommandType.SWIPE_LEFT)
            else -> result(CommandType.SWIPE_RIGHT)
        }
        if (hasPhrase("scroll down", "go down", "page down")) return result(CommandType.SCROLL_DOWN)
        if (hasPhrase("scroll up", "go up", "page up")) return result(CommandType.SCROLL_UP)
        if (hasPhrase("go back", "press back", "back", "go backward")) return result(CommandType.BACK)
        if (hasPhrase("go home", "go to home", "home screen", "press home", "show home")) return result(CommandType.HOME)
        if (hasPhrase("show recent apps", "open recent apps", "recent apps", "show recents")) return result(CommandType.RECENTS)
        if (hasPhrase("open notifications", "show notifications", "notification shade", "pull notifications")) return result(CommandType.NOTIFICATIONS)
        if (hasPhrase("open quick settings", "show quick settings", "quick settings", "open control panel")) return result(CommandType.QUICK_SETTINGS)
        if (hasPhrase("take screenshot", "capture screen", "screenshot", "take a screenshot")) return result(CommandType.SCREENSHOT)
        if (hasPhrase("swipe left", "move left")) return result(CommandType.SWIPE_LEFT)
        if (hasPhrase("swipe right", "move right")) return result(CommandType.SWIPE_RIGHT)
        if (hasPhrase("swipe up", "move up")) return result(CommandType.SWIPE_UP)
        if (hasPhrase("swipe down", "move down")) return result(CommandType.SWIPE_DOWN)

        val tapWord = fuzzy(verb, listOf("tap", "click", "select", "press"))
        if (tapWord != null && target != null) return result(CommandType.TAP_TEXT, target)
        if ((hasPhrase("long press") || hasPhrase("hold")) && words.size > 2) return result(CommandType.LONG_PRESS_TEXT, words.drop(if (verb == "long") 2 else 1).joinToString(" "))

        val openWord = fuzzy(verb, listOf("open", "launch", "start"))
        if (openWord != null && target != null) return result(CommandType.OPEN_APP, target)
        val typeWord = fuzzy(verb, listOf("type", "enter", "write"))
        if (typeWord != null && target != null) {
            val spokenVerb = Regex("\\b(type|enter|write)\\b", RegexOption.IGNORE_CASE).find(original)
            val exactPayload = spokenVerb?.let { original.substring(it.range.last + 1).trim() }
            return result(CommandType.TYPE_TEXT, exactPayload?.takeIf { it.isNotBlank() } ?: target)
        }

        // Common Hindi navigation phrases.
        if (text.contains("नीचे स्क्रॉल")) return result(CommandType.SCROLL_DOWN)
        if (text.contains("ऊपर स्क्रॉल")) return result(CommandType.SCROLL_UP)
        return unknown(original)
    }

    private fun unknown(text: String) = LocalCommand(CommandType.UNKNOWN, original = text)

    private fun distance(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in a.indices) {
            val current = IntArray(b.length + 1)
            current[0] = i + 1
            for (j in b.indices) current[j + 1] = minOf(current[j] + 1, previous[j + 1] + 1, previous[j] + if (a[i] == b[j]) 0 else 1)
            previous = current
        }
        return previous[b.length]
    }

    private fun swappedPair(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        val differences = a.indices.filter { a[it] != b[it] }
        return differences.size == 2 && differences[1] == differences[0] + 1 &&
            a[differences[0]] == b[differences[1]] && a[differences[1]] == b[differences[0]]
    }
}
