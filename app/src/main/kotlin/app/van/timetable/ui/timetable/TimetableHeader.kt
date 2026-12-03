// SPDX-License-Identifier: GPL-3.0-only
package app.van.timetable.ui.timetable

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.van.timetable.domain.Schedule
import app.van.timetable.ui.LocalVan
import com.haooz.softglass.shape.ContinuousRoundedRectangle

@Composable
internal fun TimetableHeader(
    s: Schedule,
    week: Int,
    schedules: List<Schedule>,
    daily: Boolean,
    showReturn: Boolean,
    onWeekSelected: (Int) -> Unit,
    onPrevWeek: () -> Unit,
    onNextWeek: () -> Unit,
    onToday: () -> Unit,
    onSelectSchedule: (String) -> Unit,
    nav: (String) -> Unit,
) {
    val colors = LocalVan.current
    var selectWeek by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var scheduleDropdown by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Box {
                ScheduleSwitcher(name = s.name, onClick = { scheduleDropdown = true })
                DropdownMenu(expanded = scheduleDropdown, onDismissRequest = { scheduleDropdown = false }) {
                    schedules.forEach { item ->
                        DropdownMenuItem(text = { Text(item.name) }, trailingIcon = {
                            if (item.id == s.id) Icon(Icons.Outlined.Check, "当前课表")
                        }, onClick = {
                            scheduleDropdown = false
                            if (item.id != s.id) onSelectSchedule(item.id)
                        })
                    }
                    DropdownMenuItem(text = { Text("管理全部课表") }, onClick = { scheduleDropdown = false; nav("schedules") })
                }
            }
        }
        Row(
            Modifier,
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            IconButton(onClick = { nav("import") }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Outlined.FileUpload, "导入课表", Modifier.size(22.dp))
            }
            IconButton(onClick = { nav("edit:new") }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Outlined.Add, "添加课程", Modifier.size(22.dp))
            }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Outlined.MoreVert, "课表菜单", Modifier.size(22.dp))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("课表管理") }, onClick = { menu = false; nav("schedules") })
                    DropdownMenuItem(text = { Text("排课视图设置") }, onClick = { menu = false; nav("appearance") })
                }
            }
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onPrevWeek, enabled = week > 1) { Icon(Icons.Outlined.ChevronLeft, "上一周") }
        TextButton(onClick = { selectWeek = true }, modifier = Modifier.testTag("week-selector")) {
            Text("第${week}周", fontWeight = FontWeight.SemiBold, color = colors.text)
        }
        IconButton(onClick = onNextWeek, enabled = week < s.maxWeeks) { Icon(Icons.Outlined.ChevronRight, "下一周") }
        Spacer(Modifier.weight(1f))
        if (showReturn) ReturnToWeekChip(daily = daily, compact = false) { onToday() }
    }
    if (selectWeek)
        WeekSelectorDialog(
            week = week,
            maxWeeks = s.maxWeeks,
            onDismiss = { selectWeek = false },
            onSelect = { w ->
                selectWeek = false
                onWeekSelected(w)
            },
        )
}

@Composable
private fun ScheduleSwitcher(name: String, onClick: () -> Unit) {
    val colors = LocalVan.current
    Row(
        Modifier
            .heightIn(min = 40.dp)
            .testTag("schedule-switcher")
            .clip(ContinuousRoundedRectangle(12.dp))
            .clickable(onClickLabel = "切换课表", onClick = onClick)
            .semantics { contentDescription = "切换课表，当前 $name" }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            name,
            color = colors.text,
            fontWeight = FontWeight.SemiBold,
            fontSize = 16.sp,
            lineHeight = 22.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text("▾", color = colors.muted, fontSize = 9.sp)
    }
}
