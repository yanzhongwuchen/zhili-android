package app.shiyu.journal

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.van.timetable.ui.CoursePageHeader
import app.van.timetable.ui.JournalCourseTheme
import app.van.timetable.ui.Panel
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

internal data class TransferStatus(val message: String = "", val busy: Boolean = false, val preview: Boolean = false, val done: Boolean = false)

internal class TransferModel(application: Application) : AndroidViewModel(application) {
    private val app = application as Shiyu
    val status = MutableStateFlow(TransferStatus())
    var source: File? = null
        private set
    private var prepared: JournalTransfer.Prepared? = null
    private val ioLock = Any()

    private fun work(message: String, block: () -> TransferStatus) {
        if (status.value.busy) return
        status.value = TransferStatus(message, busy = true)
        viewModelScope.launch {
            status.value = withContext(Dispatchers.IO) {
                try { synchronized(ioLock) { block() } } catch (e: Exception) { TransferStatus(e.localizedMessage ?: "文件读取失败，请重新选择。") }
            }
        }
    }
    fun export(uri: Uri) = work("正在保存本地备份…") {
        val tmp = File.createTempFile("zhili-backup-", ".zip", app.cacheDir)
        try {
            JournalTransfer.write(app, tmp)
            tmp.inputStream().use { input ->
                requireNotNull(app.contentResolver.openOutputStream(uri,"wt")) { "无法写入所选位置" }.use { output ->
                    JournalTransfer.copy(input,output,Long.MAX_VALUE)
                }
            }
        } finally { tmp.delete() }
        TransferStatus("备份已保存。", done = true)
    }
    private fun preview(file: File): TransferStatus {
        prepared?.close()
        prepared = null
        prepared = JournalTransfer.Prepared(app,file)
        return TransferStatus(prepared!!.summary(), preview = true)
    }
    fun read(uri: Uri) = work("正在核验备份内容…") {
        source?.delete()
        val file = File.createTempFile("zhili-import-", ".zip", app.cacheDir)
        source = file
        requireNotNull(app.contentResolver.openInputStream(uri)).use { input ->
            file.outputStream().use { JournalTransfer.copy(input,it,JournalTransfer.ZIP_LIMIT + 34L*1024*1024) }
        }
        preview(file)
    }
    fun reopen(name: String) = work("正在重新核验备份…") {
        require(name.matches(Regex("zhili-import-[A-Za-z0-9-]+\\.zip")))
        val file = File(app.cacheDir,name)
        source = file
        preview(file)
    }
    fun restore() = work("正在恢复数据和提醒…") {
        val file = requireNotNull(source)
        JournalTransfer.restore(app,file,requireNotNull(prepared))
        TransferStatus("恢复完成。请检查新设备的通知和准时提醒权限，在需要使用 AI 时填写密钥。", done = true)
    }
    override fun onCleared() {
        app.scope.launch { synchronized(ioLock) { prepared?.close();source?.delete() } }
    }
}

class TransferActivity : ComponentActivity() {
    private val model: TransferModel by viewModels()
    private val restoreMode by lazy { intent.getBooleanExtra("restore",false) }
    private val choose = registerForActivityResult(ActivityResultContracts.OpenDocument()) { if(it!=null)model.read(it) else if(model.status.value.message.isEmpty())finish() }
    private val create = registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { if(it!=null)model.export(it) else finish() }
    private fun pick() {
        if(restoreMode)choose.launch(arrayOf("application/zip","application/octet-stream","application/x-zip-compressed"))
        else create.launch("智理换机备份-"+LocalDate.now()+".zip")
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val title = if(restoreMode)"恢复换机备份" else "换机备份"
        enableEdgeToEdge()
        setContent {
            val state by model.status.collectAsStateWithLifecycle()
            var confirm by rememberSaveable { mutableStateOf(false) }
            JournalCourseTheme {
                Scaffold(containerColor = MaterialTheme.colorScheme.background,
                    topBar = { CoursePageHeader(title, ::finish) }) { insets ->
                    Column(Modifier.fillMaxSize().padding(insets).verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Panel {
                            Text(if (restoreMode) "从本地备份恢复" else "保存本地备份", style = MaterialTheme.typography.titleMedium)
                            Text("包含对话、归档、待确认卡、分类、打卡、课表和关联。模型密钥、外部附件原件和系统授权需在新设备单独配置。")
                        }
                        if (state.message.isNotEmpty()) Panel {
                            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text(state.message)
                        }
                        Button(modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium,
                            enabled = !state.busy, onClick = {
                                when { state.done -> finish(); state.preview -> confirm = true; else -> pick() }
                            }) {
                            Text(when { state.done -> "完成"; state.preview -> "恢复到此设备"; restoreMode -> "选择备份文件"; else -> "选择保存位置" })
                        }
                    }
                }
                if (confirm && state.preview) AlertDialog(
                    onDismissRequest = { confirm = false },
                    title = { Text("替换本机数据？") },
                    text = { Text(state.message + "\n本机现有对话、归档和课表将被替换。", Modifier.verticalScroll(rememberScrollState())) },
                    dismissButton = { TextButton(onClick = { confirm = false }) { Text("取消") } },
                    confirmButton = { TextButton(onClick = { confirm = false; model.restore() }) { Text("确认恢复") } },
                )
            }
        }
        val name=savedInstanceState?.getString("preview")
        if(name!=null&&model.status.value==TransferStatus())model.reopen(name)
        if(savedInstanceState==null)pick()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if(model.status.value.preview)outState.putString("preview",model.source?.name)
    }
}
