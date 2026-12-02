package com.luma.companion.automation

import android.content.Context
import java.util.Locale

object VoiceLanguage {
    const val PREFS = "luma_preferences"
    const val KEY = "voice_language"
    const val ENGLISH = "en-IN"
    const val HINDI = "hi-IN"

    fun selected(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, ENGLISH) ?: ENGLISH

    fun isHindi(context: Context): Boolean = selected(context).startsWith("hi")

    fun locale(context: Context): Locale = if (isHindi(context)) Locale("hi", "IN") else Locale("en", "IN")
}
