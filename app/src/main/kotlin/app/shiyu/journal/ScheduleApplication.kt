// SPDX-License-Identifier: GPL-3.0-only
package app.shiyu.journal

import android.app.Application
import app.van.timetable.data.Store
import app.van.timetable.system.AppDiagnostics
import app.van.timetable.system.Scheduler
import app.van.timetable.widget.WidgetMonetHelper
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

abstract class ScheduleApplication : Application() {
    abstract fun textSetupIntent(): android.content.Intent
    @Throws(Exception::class) abstract fun readTextChannel(): app.van.timetable.ai.ApiConfig?
    @Throws(Exception::class) abstract fun saveTextChannel(config: app.van.timetable.ai.ApiConfig)
    @Throws(Exception::class) abstract fun clearTextChannel()

    val store by lazy { Store(this) }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    // The home screen and automatic sync consume the same decoded Room/DataStore snapshot.
    val schedulePreferences = flow {
        emitAll(combine(store.schedules, store.preferences) { schedules, preferences ->
            schedules to preferences
        })
    }.distinctUntilChanged().shareIn(scope, SharingStarted.Lazily, replay = 1)
    private val resumes = MutableStateFlow(0L)

    fun onTimetableResumed() { resumes.update { it + 1 } }

    @OptIn(FlowPreview::class)
    override fun onCreate() {
        super.onCreate()
        WidgetMonetHelper.installWallpaperObserver(this)
        scope.launch {
            // Wait for the first stored snapshot, even if onResume arrives first.
            combine(schedulePreferences, resumes) { _, _ -> Unit }.debounce(150)
                .collect {
                    try {
                        Scheduler.reconcile(this@ScheduleApplication)
                        AppDiagnostics.recovered("auto-sync")
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        AppDiagnostics.report("auto-sync", e, "课程提醒与小组件刷新失败")
                    }
                }
        }
    }
}
