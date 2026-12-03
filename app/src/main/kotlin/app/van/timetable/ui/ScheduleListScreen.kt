// SPDX-License-Identifier: GPL-3.0-only
package app.van.timetable.ui

import android.content.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.van.timetable.domain.*

@Composable
fun ScheduleList(state: VanState, vm: VanViewModel, nav: (String) -> Unit) {
    var delete by remember { mutableStateOf<Schedule?>(null) }
    var newSemesterTarget by remember { mutableStateOf<Schedule?>(null) }
    var nextMonday by remember { mutableStateOf(mondayNow().toString()) }
    var nextWeeks by remember { mutableStateOf("20") }
    var nextName by remember { mutableStateOf("") }
    var semesterError by remember { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { nav("newSchedule") }, modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                Text("新建课表")
            }
            OutlinedButton(onClick = { nav("import") }, modifier = Modifier.weight(1f), shape = MaterialTheme.shapes.medium) {
                Text("导入新课表")
            }
        }
        state.schedules.forEachIndexed { idx, s ->
            Panel {
                var expanded by remember(s.id) { mutableStateOf(false) }
                val active = s.id == state.preferences.activeScheduleId
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(s.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Box {
                        IconButton(onClick = { expanded = true }) { Icon(Icons.Outlined.MoreHoriz, "更多课表操作") }
                        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                            fun act(block: () -> Unit) { expanded = false; block() }
                            if (!active) DropdownMenuItem(text = { Text("启用") }, onClick = { act { vm.prefs { it.copy(activeScheduleId = s.id) } } })
                            if (idx > 0) DropdownMenuItem(text = { Text("上移") }, onClick = { act { vm.moveSchedule(s.id, -1) } })
                            if (idx < state.schedules.lastIndex) DropdownMenuItem(text = { Text("下移") }, onClick = { act { vm.moveSchedule(s.id, 1) } })
                            DropdownMenuItem(text = { Text("开启新学期") }, onClick = { act {
                                nextMonday = mondayNow().toString()
                                nextWeeks = s.maxWeeks.toString()
                                nextName = s.name
                                semesterError = ""
                                newSemesterTarget = s
                            } })
                            DropdownMenuItem(text = { Text("复制") }, onClick = { act { vm.save(Importers.freshCopy(s, "${s.name}副本")) } })
                            DropdownMenuItem(text = { Text("分享") }, onClick = { act { nav("share:${s.id}") } })
                            DropdownMenuItem(text = { Text("删除", color = MaterialTheme.colorScheme.error) }, onClick = { act { delete = s } })
                        }
                    }
                }
                Muted("${s.courses.size} 门课程 · ${s.source} · ${s.week1Monday} 起 · ${s.maxWeeks} 周")
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (active) Text("已启用", color = LocalVan.current.blue, style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { nav("schedule:${s.id}") }) { Text("课表设置") }
                }
            }
        }
    }
    delete?.let { s ->
        Confirm("删除课表", "将删除“${s.name}”及其课程和调课。如果它已启用，提醒和小组件将停止展示其课程。", { delete = null }) {
            vm.delete(s.id)
            delete = null
        }
    }
    newSemesterTarget?.let { s ->
        AlertDialog(
            onDismissRequest = { newSemesterTarget = null },
            title = { Text("开启新学期") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Muted("将复用“${s.name}”的作息与总周数设置，并清空当前课程、假期与调课记录。")
                    Field(nextName, { nextName = it }, "课表名称")
                    CalendarDateField("第1周周一", nextMonday, { nextMonday = it }, onlyMondays = true)
                    Field(nextWeeks, { nextWeeks = it }, "总周数")
                    if (semesterError.isNotEmpty()) Text(semesterError, color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    runCatching {
                        val weeks = nextWeeks.toInt()
                        val candidate = CourseEngine.startNewSemester(s, nextMonday, weeks, nextName)
                        Validation.requireValid(candidate)
                        vm.startNewSemester(s, nextMonday, weeks, nextName)
                        newSemesterTarget = null
                    }.onFailure { semesterError = it.message.orEmpty() }
                }) { Text("确认开启") }
            },
            dismissButton = { TextButton(onClick = { newSemesterTarget = null }) { Text("取消") } },
        )
    }
}
