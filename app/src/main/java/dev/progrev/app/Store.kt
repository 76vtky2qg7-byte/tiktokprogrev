package dev.progrev.app

import android.content.Context
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class Store(context: Context) {
    val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    fun number(key: String, default: Int) = prefs.getInt(key, default)
    val low get() = number("low", 6)
    val high get() = number("high", 12)
    val randomFavorites get() = prefs.getBoolean("randomFavorites", false)
    val minutes get() = ScreenCatalog.sessionMinutes(number("minutes", 15))
    val history get() = prefs.getString("history", "").orEmpty()

    fun log(message: String) {
        val entry = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm:ss")) + "   " + message
        prefs.edit().putString("history", (entry + "\n" + history).lineSequence().take(80).joinToString("\n")).apply()
    }
}
