// SPDX-License-Identifier: GPL-3.0-only
package app.van.timetable.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.van.timetable.domain.*
import app.van.timetable.system.AssistantDraft
import app.van.timetable.system.DocumentSource
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.*

@Composable
internal fun AiAssistantScreen(schedule: Schedule?, prefs: Preferences, vm: VanViewModel, startInNotice: Boolean, onDraft: (DocumentSource) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var confirmation by remember { mutableStateOf("") }
    var launchedFor by rememberSaveable { mutableStateOf<String?>(null) }
    var planKind by rememberSaveable { mutableStateOf("") }
    var plan by rememberSaveable { mutableStateOf("") }
    val assistant = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val data = result.data
            val kind = data?.getStringExtra("task")
            if (kind == "Move" || kind == "Study") {
                val raw = data.getStringExtra("proposal").orEmpty()
                if (schedule == null || schedule.id != launchedFor) message = "课表已切换，请重新生成建议。"
                else if (raw.length in 2..4096 && runCatching { org.json.JSONObject(raw) }.isSuccess) {
                    planKind = kind
                    plan = raw
                } else message = "建议格式无效，请重新生成。"
            } else runCatching { AssistantDraft.readDraft(requireNotNull(data)) }
                .onSuccess(onDraft)
                .onFailure { message = "无法读取课程草稿，请重新识别。" }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (schedule != null && schedule.id == launchedFor && plan.isNotEmpty()) {
            AssistantPlanReview(planKind, plan, schedule, prefs.globalDayOverrides, vm) { note ->
                plan = ""
                message = ""
                confirmation = note
            }
        }
        Panel {
            Text("AI 课表助手", style = MaterialTheme.typography.titleLarge)
            Muted("问课、调课、制订复习计划，或从班群截图整理作业与考试。")
                Button(enabled = !busy, onClick = {
                    if (busy) return@Button
                    busy = true
                    message = ""
                    confirmation = ""
                    scope.launch {
                        try {
                            val launch = Intent(context, app.van.timetable.ai.AssistantActivity::class.java).putExtra("startInNotice", startInNotice)
                                .putExtra("plannerVersion", 1)
                                .putExtra("zone", schedule?.zone ?: ZoneId.systemDefault().id)
                                .putExtra("hasSchedule", schedule != null)
                            if (schedule != null) {
                                launch.putExtra("agenda", withContext(Dispatchers.Default) { agendaForAssistant(schedule, prefs) })
                            }
                            launchedFor = schedule?.id
                            plan = ""
                            assistant.launch(launch)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            message = "无法打开课表助手，请重试。"
                        } finally {
                            busy = false
                        }
                    }
                }) { Text(if (busy) "正在准备课表…" else "打开课表助手") }
            if (message.isNotEmpty()) Text(message, color = MaterialTheme.colorScheme.error)
            else if (confirmation.isNotEmpty()) Text(confirmation, color = MaterialTheme.colorScheme.primary)
        }
    }
}

private fun agendaForAssistant(s: Schedule, prefs: Preferences): String = buildString {
    val today = LocalDate.now(ZoneId.of(s.zone))
    appendLine("今天是 $today，课表时区 ${s.zone}。以下列出含具体时间的课程。")
    for (offset in 0L..6L) {
        val date = today.plusDays(offset)
        appendLine("$date 星期${"一二三四五六日"[date.dayOfWeek.value - 1]}")
        val lessons = CourseEngine.resolveDay(s, date, prefs.globalDayOverrides)
        if (lessons.isEmpty()) appendLine("无定时课程")
        for (lesson in lessons) {
            val line = "${lesson.start}–${lesson.end} ${lesson.course.name} ${lesson.place}"
            if (length + line.length > 16000) {
                appendLine("摘要已达上限，其余安排未附带。")
                return@buildString
            }
            appendLine(line.trimEnd())
        }
    }
}
