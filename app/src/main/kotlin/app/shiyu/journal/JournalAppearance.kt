package app.shiyu.journal

import android.content.SharedPreferences
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

@Composable
internal fun journalAppearance(): String {
    val organizer = (LocalContext.current.applicationContext as Shiyu).org
    fun read() = organizer.options().optString("theme", "system")
    var mode by remember(organizer) { mutableStateOf(read()) }
    DisposableEffect(organizer) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "options" || key == null) mode = read()
        }
        organizer.prefs.registerOnSharedPreferenceChangeListener(listener)
        mode = read()
        onDispose { organizer.prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return mode
}
