package app.shiyu.journal

import android.app.Activity
import android.content.Context
import app.van.timetable.domain.AppRelease
import app.van.timetable.domain.UpdateCheck
import app.van.timetable.system.UpdateInstaller
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

internal object JournalReleases {
    private const val REPO = "yanzhongwuchen/zhili-android"
    private const val API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val RELEASES = "https://github.com/$REPO/releases"
    private const val MIRROR = UpdateCheck.DEFAULT_MIRROR

    data class Found(val release: AppRelease, val source: String, val mirrorOnly: Boolean)

    fun latest(current: String, preference: String, arm64: Boolean = false, read: (String) -> String = ::get): Found {
        val sources = when (preference) {
            "github" -> listOf(UpdateCheck.GITHUB)
            "mirror" -> listOf(MIRROR, UpdateCheck.GITHUB)
            else -> listOf(UpdateCheck.GITHUB, MIRROR)
        }
        var cached: Found? = null
        var error = "没有可用的正式发布信息"
        for (source in sources) {
            try {
                val mirror = source == MIRROR
                val raw = read(if (mirror) "https://$MIRROR/$API" else API)
                val release = UpdateCheck.parseLatestReleaseJson(raw, preserveMarkdown = true) { version, assets ->
                    val universal = "zhili-$version.apk"
                    val names = if (arm64) listOf("zhili-$version-arm64.apk", universal) else listOf(universal)
                    names.firstNotNullOfOrNull { name -> assets.firstOrNull { it.name==name && it.sha256!=null && (it.size?:0)>0 } }
                } ?: throw IOException("版本信息格式无效")
                val asset = release.apk
                if (release.pageUrl != "$RELEASES/tag/${release.tag}" || asset == null ||
                    asset.url != "$RELEASES/download/${release.tag}/${asset.name}" ||
                    asset.sha256 == null || (asset.size ?: 0L) <= 0L
                ) throw IOException("发布附件或校验信息不完整")
                val found = Found(release, source, mirror)
                if (!mirror || UpdateCheck.isNewer(release.version, current)) return found
                cached = found // A mirror can lag behind the official latest release.
            } catch (e: IOException) {
                error = "$source · ${e.localizedMessage.orEmpty()}"
            }
        }
        return cached ?: throw IOException("检查失败，请更换查询源后重试。$error")
    }

    private fun get(url: String): String {
        val conn = URL(url).openConnection() as HttpsURLConnection
        try {
            conn.connectTimeout = 8000
            conn.readTimeout = 12000
            conn.useCaches = false
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "Zhili-Android")
            if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val buffer = CharArray(8192)
                val body = StringBuilder()
                while (true) {
                    val n = reader.read(buffer)
                    if (n < 0) break
                    if (body.length + n > 512 * 1024) throw IOException("版本信息过大")
                    body.append(buffer, 0, n)
                }
                body.toString()
            }
        } finally { conn.disconnect() }
    }
}

class JournalUpdates(private val context: Context) {
    private val prefs = context.getSharedPreferences("update-sources", Context.MODE_PRIVATE)
    private val worker = Executors.newSingleThreadExecutor()
    private val current = context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()
    private data class State(val phase: String = "idle", val message: String = "", val release: AppRelease? = null)
    @Volatile private var state = State()

    fun snapshot(): JSONObject {
        val s = state
        return JSONObject().put("phase", s.phase).put("message", s.message)
            .put("notes", s.release?.notes.orEmpty()).put("version", s.release?.version.orEmpty())
            .put("query", prefs.getString("query", "auto"))
            .put("download", prefs.getString("download", UpdateCheck.DEFAULT_MIRROR))
    }

    fun select(query: String, download: String) {
        require(query in listOf("auto", "mirror", "github") && download in UpdateCheck.downloadSourceNames)
        check(!busy()) { "请等待当前操作完成" }
        if (query != prefs.getString("query", "auto")) state = State()
        prefs.edit().putString("query", query).putString("download", download).apply()
    }

    private fun busy() = state.phase == "checking" || state.phase == "downloading"

    fun check() {
        if (busy()) return
        val query = prefs.getString("query", "auto").orEmpty()
        state = State("checking", "正在查询正式版…")
        worker.execute {
            state = try {
                val found = JournalReleases.latest(current, query, "arm64-v8a" in android.os.Build.SUPPORTED_ABIS)
                val version = found.release.version
                when {
                    UpdateCheck.isNewer(version, current) ->
                        State("available", "${found.source} · 发现智理 $version", found.release)
                    found.mirrorOnly ->
                        State("idle", "镜像当前可见 $version，GitHub 暂未能确认最新版本。", found.release)
                    else -> State("idle", "GitHub 最新正式版 $version，当前已安装 $current。", found.release)
                }
            } catch (e: Exception) { State("idle", e.localizedMessage ?: "查询失败，请重试") }
        }
    }

    fun download() {
        val previous = state
        val release = previous.release ?: return
        val asset = release.apk ?: return
        if (previous.phase != "available") return
        state = State("downloading", "正在连接下载源…", release)
        val source = prefs.getString("download", UpdateCheck.DEFAULT_MIRROR).orEmpty()
        worker.execute {
            try {
                val result = UpdateInstaller.download(context, asset, release.version, source != UpdateCheck.GITHUB, source,
                    onStage = { stage ->
                        val message = when (stage) {
                            is UpdateInstaller.Stage.Connecting -> "正在连接 ${stage.sourceName}（${stage.index}/${stage.count}）"
                            is UpdateInstaller.Stage.Downloading -> "${stage.sourceName} · 已下载 ${stage.bytes * 100 / asset.size!!}%"
                            is UpdateInstaller.Stage.Verifying -> "正在校验安装包和签名…"
                            UpdateInstaller.Stage.Ready -> "安装包已就绪"
                        }
                        state = State("downloading", message, release)
                    })
                state = when (result) {
                    is UpdateInstaller.Download.Ready -> State("ready", "校验通过，可以安装智理 ${release.version}。", release)
                    is UpdateInstaller.Download.Failed -> previous.copy(message = result.message)
                }
            } catch (e: Exception) { state = previous.copy(message = e.localizedMessage ?: "下载失败，请重试") }
        }
    }

    fun install(activity: Activity) {
        val s = state
        val release = s.release ?: return
        if (s.phase != "ready") return
        if (!UpdateInstaller.canInstall(activity)) {
            state = s.copy(message = "请允许智理安装更新，返回后点「安装更新」。")
            check(UpdateInstaller.openInstallSettings(activity)) { "请在系统设置中允许智理安装应用" }
            return
        }
        val file = UpdateInstaller.cachedFile(context, release.version)
        if (!file.isFile) {
            state = State("available", "系统已清理缓存，请重新下载。", release)
            return
        }
        check(UpdateInstaller.install(activity, file)) { "无法打开系统安装器，请检查系统设置" }
    }
}
