// SPDX-License-Identifier: GPL-3.0-only
package app.van.timetable.ai

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import app.shiyu.journal.ScheduleNotices
import app.shiyu.journal.Home
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import java.time.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun ScreenshotPicker(vm: AssistantModel) {
    val context=LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val text = result.data?.getStringExtra("text")
            if (!text.isNullOrBlank()) vm.edit(text)
            else vm.error = result.data?.getStringExtra("error") ?: "未能读取截图"
        }
    }
    Text("截图在手机上识别。你可以修改文字，再发送给 API 提取作业和考试。")
    OutlinedButton(enabled = !vm.busy, onClick = {
        runCatching { picker.launch(Intent(context, app.van.timetable.system.NoticeOcrActivity::class.java)) }
            .onFailure { vm.error = "无法打开本机截图识别，可直接粘贴通知。" }
    }) { Text("选择班群截图") }
}

@Composable
internal fun NoticeReview(raw: String, zone: ZoneId) {
    val rows = remember(raw) { JSONArray(raw) }
    Text("核对 ${rows.length()} 项 · ${zone.id}", style = MaterialTheme.typography.titleMedium)
    var selected by rememberSaveable { mutableIntStateOf(0) }
    if (rows.length() > 1) for (i in 0 until rows.length()) {
        val item = rows.getJSONObject(i)
        FilterChip(selected == i, onClick = { selected = i },
            label = { Text("${item.getString("kind")} · ${item.getString("title")}") })
    }
    val drafts = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    drafts.SaveableStateProvider(selected) { NoticeRow(rows.getJSONObject(selected), zone) }
}

@Composable
private fun NoticeRow(row: JSONObject, zone: ZoneId) {
    val context = LocalContext.current
    var kind by rememberSaveable { mutableStateOf(row.getString("kind").ifBlank { "作业" }) }
    var title by rememberSaveable { mutableStateOf(row.getString("title")) }
    var details by rememberSaveable { mutableStateOf(row.getString("details")) }
    var place by rememberSaveable { mutableStateOf(row.getString("place")) }
    var date by rememberSaveable { mutableStateOf(row.getString("date")) }
    var time by rememberSaveable { mutableStateOf(row.getString("time")) }
    var lead by rememberSaveable { mutableStateOf("15") }
    var note by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    var reminderId by rememberSaveable { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    fun save() {
        if (saving) return
        val draft = runCatching {
            require(title.isNotBlank() && kind in listOf("作业", "考试")) { "请核对类型和标题。" }
            val day = LocalDate.parse(date.trim())
            val onlyDate = time.isBlank()
            val due = if (onlyDate) day.atStartOfDay(zone) else day.atTime(LocalTime.parse(time.trim())).atZone(zone)
            val instant = due.toInstant().toEpochMilli()
            val at = if (onlyDate || lead.isBlank()) 0L else {
                val minutes = lead.toIntOrNull()
                require(minutes != null && minutes in 0..10080) { "提前量需为 0–10080 分钟。" }
                (instant - minutes * 60000L).also {
                    require(it > System.currentTimeMillis()) { "提醒时间已过，可清空提前量仅存入日程。" }
                }
            }
            NoticeAlarm(kind, title.trim(), details.trim(), place.trim(), instant, at, zone.id,
                dateOnly = if (onlyDate) day.toString() else "")
        }.getOrElse { note = it.message ?: "请核对提醒内容。"; return }
        val alarm = reminderId?.let { draft.copy(id = it) } ?: draft
        reminderId = alarm.id
        val label = if (alarm.at == 0L) "已存入日程" else "已存入日程，提前 $lead 分钟提醒"
        saving = true
        scope.launch {
            try {
                note = withContext(NoticeAlarms.dispatcher) {
                    ScheduleNotices.save(context, alarm)
                    label
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                note = e.message ?: "提醒保存失败"
            } finally {
                saving = false
            }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) save() else note = "通知权限未开启，请在系统通知设置中允许后重试。"
    }
    Card {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (k in listOf("作业", "考试")) FilterChip(kind == k, { kind = k; note = "" }, label = { Text(k) })
            }
            NoticeField(title, "标题") { title = it; note = "" }
            NoticeField(details, "要求或考试范围") { details = it; note = "" }
            NoticeField(place, "地点或提交方式") { place = it; note = "" }
            NoticeField(date, "日期 YYYY-MM-DD") { date = it; note = "" }
            NoticeField(time, if (kind == "考试") "开考时间 HH:mm" else "截止时间 HH:mm") { time = it; note = "" }
            NoticeField(lead, "提前提醒（分钟，留空仅存日程）") { lead = it; note = "" }
            Button(enabled = !saving, onClick = {
                if (time.isNotBlank() && lead.isNotBlank() && Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                else save()
            }) { Text(if (saving) "正在保存…" else "确认存入日程") }
            if (note.isNotEmpty()) Text(note)
        }
    }
}

@Composable
private fun NoticeField(value: String, label: String, change: (String) -> Unit) {
    OutlinedTextField(value, { if (it.length <= 1500) change(it) }, Modifier.fillMaxWidth(), label = { Text(label) })
}

@Composable
internal fun SavedNoticeAlarms() {
    val context = LocalContext.current
    TextButton(onClick = {
        context.startActivity(Intent(context, Home::class.java).putExtra("widgetRoute", "schedule")
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }) { Text("查看智理日程") }
}
