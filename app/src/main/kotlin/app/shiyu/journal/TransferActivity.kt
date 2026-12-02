package app.shiyu.journal

import android.app.AlertDialog
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.*
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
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
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (24*resources.displayMetrics.density).toInt()
            setPadding(padding,padding+40,padding,padding)
        }
        column.addView(TextView(this).apply { text=title;textSize=24f })
        column.addView(TextView(this).apply {
            text="包含对话、归档、待确认卡、分类、打卡、课表和关联。模型密钥、外部附件原件和系统授权需在新设备单独配置。"
            textSize=16f;setPadding(0,32,0,32)
        })
        val status = TextView(this)
        val action = Button(this)
        column.addView(status);column.addView(action)
        setContentView(column)
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { model.status.collect { state ->
            status.text=state.message
            action.isEnabled=!state.busy
            action.text=when { state.done->"完成";state.preview->"恢复到此设备";restoreMode->"选择备份文件";else->"选择保存位置" }
            action.setOnClickListener {
                when { state.done->finish()
                    state.preview->AlertDialog.Builder(this@TransferActivity).setTitle("替换本机数据？")
                        .setMessage(state.message+"\n本机现有对话、归档和课表将被替换。")
                        .setNegativeButton("取消",null).setPositiveButton("确认恢复") { _,_->model.restore() }.show()
                    else->pick()
                }
            }
        } } }
        val name=savedInstanceState?.getString("preview")
        if(name!=null&&model.status.value==TransferStatus())model.reopen(name)
        if(savedInstanceState==null)pick()
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if(model.status.value.preview)outState.putString("preview",model.source?.name)
    }
}
