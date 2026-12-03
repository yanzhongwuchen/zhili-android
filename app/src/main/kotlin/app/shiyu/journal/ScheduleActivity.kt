// SPDX-License-Identifier: GPL-3.0-only
package app.shiyu.journal

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.van.timetable.ui.*

class ScheduleActivity : ComponentActivity() {
    private val vm: VanViewModel by viewModels()
    private var launchIntent by mutableStateOf<Intent?>(null)
    private var launchSequence by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (forwardLegacyWidget(intent)) return
        enableEdgeToEdge()
        launchSequence = savedInstanceState?.getInt("launchSequence") ?: 0
        launchIntent = intent
        setContent {
            val state by vm.state.collectAsStateWithLifecycle()
            val target = launchIntent ?: intent
            JournalCourseTheme(state.preferences.fontScale) {
                ScheduleScreens(
                    vm,
                    target.getStringExtra("courseId"),
                    target.getStringExtra("date"),
                    target.getStringExtra("scheduleId"),
                    target.getBooleanExtra("openTimetable", false),
                    launchSequence,
                    target.getStringExtra("sessionId"),
                    target.getStringExtra("originalDate"),
                    target.getStringExtra("route"),
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (forwardLegacyWidget(intent)) return
        setIntent(intent)
        launchIntent = intent
        launchSequence++
    }

    private fun forwardLegacyWidget(intent: Intent): Boolean {
        if (intent.data?.scheme != "van" || intent.data?.host != "widget") return false
        startActivity(Intent(this, Home::class.java).putExtra("widgetRoute", "schedule")
            .putExtra("date", intent.getStringExtra("date")).putExtra("scheduleId", intent.getStringExtra("scheduleId"))
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
        return true
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putInt("launchSequence", launchSequence)
        super.onSaveInstanceState(outState)
    }

    override fun onResume() {
        super.onResume()
        (application as ScheduleApplication).onTimetableResumed()
    }
}
