// SPDX-License-Identifier: GPL-3.0-only
package app.van.timetable.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.van.timetable.domain.Preferences

@Composable
internal fun TimetableDisplay(p: Preferences, vm: VanViewModel) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Panel {
            Text("主题")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((id, label) in listOf("system" to "系统", "light" to "浅色", "dark" to "深色")) {
                    FilterChip(p.theme == id, { vm.prefs { it.copy(theme = id) } }, { Text(label) })
                }
            }
        }
        Panel {
            Text("课表字号")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((scale, label) in listOf(.85f to "小", 1f to "标准", 1.15f to "大", 1.3f to "更大")) {
                    FilterChip(p.fontScale == scale, { vm.prefs { it.copy(fontScale = scale) } }, { Text(label) })
                }
            }
            Toggle("自动适配整周", p.fitWeek, { value -> vm.prefs { it.copy(fitWeek = value) } })
            Toggle("显示周末", p.showWeekend, { value -> vm.prefs { it.copy(showWeekend = value) } })
        }
    }
}
