// SPDX-License-Identifier: GPL-3.0-only
package app.van.timetable.ui

import android.Manifest
import android.app.AlarmManager
import android.content.*
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.van.timetable.domain.*
import app.van.timetable.system.Scheduler
import app.van.timetable.ui.nexio.WallpaperStore
import app.van.timetable.ui.nexio.toCardSoftGlassStyle
import app.van.timetable.ui.nexio.vanSoftGlassBackdrop
import com.haooz.softglass.backdrop.backdrops.layerBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import com.haooz.softglass.platform.isRenderEffectSupported
import com.haooz.softglass.shape.ContinuousRoundedRectangle
import kotlin.math.roundToInt

@Composable
fun NotificationSettings(p: Preferences, vm: VanViewModel) {
    val context = LocalContext.current
    val manager = context.getSystemService(AlarmManager::class.java)
    var lead by rememberSaveable(p.leadMinutes) { mutableStateOf(p.leadMinutes.toString()) }
    var error by remember { mutableStateOf("") }
    var refresh by remember { mutableIntStateOf(0) }
    val launcher =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            refresh++
            vm.refreshWidgets()
        }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Panel {
            Toggle(
                "课前提醒",
                p.reminders,
                { v ->
                    vm.prefs { it.copy(reminders = v) }
                    if (v && Build.VERSION.SDK_INT >= 33)
                        launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                },
            )
            Toggle(
                "当前／下一节状态通知",
                p.statusNotification,
                { v -> vm.prefs { it.copy(statusNotification = v) } },
            )
            Field(lead, { lead = it }, "提前分钟数")
            Button(
                onClick = {
                    val value = lead.toIntOrNull()
                    if (value == null || value !in 0..1440) error = "填写0–1440之间的整数"
                    else vm.prefs { it.copy(leadMinutes = value) }
                }
            ) {
                Text("保存提前量")
            }
            if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
        }
        Panel {
            val notificationAllowed =
                androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
            val exact = Build.VERSION.SDK_INT < 31 || manager.canScheduleExactAlarms()
            Text("通知：${if(notificationAllowed)"已允许"else"尚未允许"}")
            Text("精确提醒：${if(exact)"已允许"else"普通提醒，可能延迟"}")
            TextButton(
                onClick = {
                    if (Build.VERSION.SDK_INT >= 31)
                        context.startActivity(
                            Intent(
                                Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                Uri.parse("package:${context.packageName}"),
                            )
                        )
                    refresh++
                }
            ) {
                Text("打开精确提醒授权")
            }
            TextButton(
                onClick = {
                    context.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    )
                    refresh++
                }
            ) {
                Text("打开系统通知设置")
            }
            TextButton(onClick = { refresh++ }) { Text("重新检查状态 $refresh") }
        }
        Panel {
            Text("课程通知测试", fontWeight = FontWeight.Medium)
            Button(onClick = { Scheduler.testNotification(context) }) { Text("发送测试通知") }
        }
    }
}

@Composable
fun About() {
    val context = LocalContext.current
    val version =
        remember(context) {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
        }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Panel {
            Text("智理 $version · 课表", style = MaterialTheme.typography.headlineSmall)
            Text("课表引擎来自 van课表 0.5.32")
            Muted("不同教务系统、实际导出文件与国产系统通知仍需要验证。")
        }
        Panel {
            Text("隐私说明", fontWeight = FontWeight.Medium)
            Text(
                "课程与设置保存在本机，不收集使用统计。教务登录内容直接进入学校网站，App不读取或保存账号密码。默认导入完成清除登录会话；可主动保留。导出文件包含你选择的课程信息，请自行决定分享对象。备份不包含登录Cookie和系统权限。"
            )
            Text(
                "AI 课表助手共用智理的文本模型，点击发送后直接请求所选服务商。问答可附上勾选的课程摘要。调课和复习只发送你的要求及参考日期，在手机上检查空档。截图在本机识别，只发送你核对后的文字。密钥和已设的提醒保存在手机上。"
            )
        }
        Panel {
            Text("帮助", fontWeight = FontWeight.Medium)
            Text(
                "PDF、Excel和课表图片先核对识别结果；缺少的星期、节次或周次需补全。图片和PDF在本机识别，请使用包含表头的清晰完整课表。CSV、Excel和图片通常不携带作息与开学日期，保存前必须核对。教务获取失败时进入所选学期的个人课表页后手动获取。已结束课程只在小组件隐藏，App日列表仍可查。后台刷新和提醒受系统授权及省电策略影响。"
            )
            Text("完整恢复会替换全部课表，操作前自动保存本机恢复快照。")
        }
        Action("开源与第三方许可", "查看本地许可声明") {
            context.startActivity(Intent(context, app.van.timetable.LicenseActivity::class.java))
        }
    }
}
