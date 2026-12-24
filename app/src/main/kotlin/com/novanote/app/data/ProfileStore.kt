package com.novanote.app.data

import android.content.SharedPreferences

/** The student's own settings. Everything stays on the device and is added to the model's instructions. */
class ProfileStore(private val prefs: SharedPreferences) {
    companion object {
        val LEVELS = listOf("School", "College", "University", "Professional")
        val STYLES = listOf("Short and direct", "Detailed", "Simple words")
    }

    var level: String
        get() = prefs.getString("profile_level", "") ?: ""
        set(v) = prefs.edit().putString("profile_level", v).apply()
    var goal: String
        get() = prefs.getString("profile_goal", "") ?: ""
        set(v) = prefs.edit().putString("profile_goal", v.trim().take(80)).apply()
    var style: String
        get() = prefs.getString("profile_style", "") ?: ""
        set(v) = prefs.edit().putString("profile_style", v).apply()

    /** One short paragraph for the system prompt, or "" when nothing is set. */
    fun snippet(): String {
        val parts = ArrayList<String>()
        if (level.isNotBlank()) parts += "level: $level"
        if (goal.isNotBlank()) parts += "studying for: $goal"
        val about = if (parts.isEmpty()) "" else "About the student - " + parts.joinToString(", ") + "."
        val how = when (style) {
            "Short and direct" -> "Keep answers short and direct."
            "Detailed" -> "Give detailed, step-by-step answers."
            "Simple words" -> "Use simple everyday words."
            else -> ""
        }
        return listOf(about, how).filter { it.isNotBlank() }.joinToString(" ")
    }
}
