package app.shiyu.journal

import android.app.Activity
import android.content.Context
import android.os.Handler
import android.os.Looper
import app.van.timetable.domain.ApkAsset
import app.van.timetable.system.firstResponsive
import org.json.JSONArray
import app.van.timetable.domain.AppRelease
import app.van.timetable.domain.UpdateCheck
import app.van.timetable.system.UpdateInstaller
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

internal object JournalReleases {
    private const val REPO = "vanvan-program/zhili-android"
    private const val API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val RELEASES = "https://github.com/$REPO/releases"
    private const val MIRROR = UpdateCheck.DEFAULT_MIRROR

    data class Found(val release: AppRelease, val source: String, val mirrorOnly: Boolean)

    fun latest(current: String, preference: String, arm64: Boolean = false, read: (String) -> String = ::get): Found {
        fun fetch(source: String): Found {
            val mirror = source != UpdateCheck.GITHUB
            val raw = read(if (mirror) "https://$source/$API" else API)
            val release = UpdateCheck.parseLatestReleaseJson(raw, preserveMarkdown = true) { version, assets ->
                val universal = "zhili-$version.apk"
                val names = if (arm64)
                    listOf("zhili-aarch64-$version.apk", "zhili-$version-arm64.apk", universal)
                else listOf(universal)
                names.firstNotNullOfOrNull { name ->
                    assets.firstOrNull { it.name == name && it.sha256 != null && (it.size ?: 0) > 0 }
                }
            } ?: throw IOException("版本信息格式无效")
            val asset = release.apk
            if (release.pageUrl != "$RELEASES/tag/${release.tag}" || asset == null ||
                asset.url != "$RELEASES/download/${release.tag}/${asset.name}" ||
                asset.sha256 == null || (asset.size ?: 0L) <= 0L
            ) throw IOException("发布附件或校验信息不完整")
            return Found(release, source, mirror)
        }
        if (preference == "github") return fetch(UpdateCheck.GITHUB)
        var cached: Found? = null
        fun usable(found: Found): Boolean {
            if (!found.mirrorOnly || UpdateCheck.isNewer(found.release.version, current)) return true
            if (cached == null || UpdateCheck.isNewer(found.release.version, cached!!.release.version)) cached = found
            return false
        }
        if (preference == "auto") {
            val found = firstResponsive(listOf(UpdateCheck.GITHUB) + UpdateCheck.apiMirrors, 12000, ::fetch, ::usable)
            if (found != null) return found
        } else {
            val mirror = if (preference in UpdateCheck.apiMirrors) preference else MIRROR
            for (source in listOf(mirror, UpdateCheck.GITHUB)) {
                val found = try { fetch(source) } catch (_: IOException) { continue }
                if (usable(found)) return found
            }
        }
        return cached ?: throw IOException("检查失败，请检查网络或更换查询源后重试。")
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

    private val main = Handler(Looper.getMainLooper())
    private var foreground: Activity? = null

    // Remember the verified package and the one user-initiated handoff across activity/process recreation.
    private fun savePending(release: AppRelease, step: String) {
        val asset = requireNotNull(release.apk)
        val pending = JSONObject().put("step", step).put("version", release.version)
            .put("url", asset.url).put("name", asset.name).put("size", asset.size).put("digest", asset.sha256)
        prefs.edit().putString("pending", pending.toString()).apply()
    }

    init {
        prefs.getString("pending", null)?.let { raw ->
            val item = runCatching { JSONObject(raw) }.getOrNull()
            val version = item?.optString("version").orEmpty()
            if (item != null && UpdateCheck.isNewer(version, current)) {
                val asset = ApkAsset(item.getString("name"), item.getString("url"), item.getString("digest"), item.getLong("size"))
                val release = AppRelease(version, "v$version", "智理 $version", "", "", asset.url.substringBefore("/download/") + "/tag/v$version", asset)
                val step = item.optString("step", "ready")
                state = State("downloading", "正在核对已下载的安装包…", release)
                worker.execute {
                    val valid = UpdateInstaller.verifiedCache(context, version, asset)
                    main.post {
                        if (!valid) {
                            prefs.edit().remove("pending").apply()
                            state = State("available", "安装包缓存已失效，请重新下载。", release)
                        } else {
                            state = State(step, "安装包已就绪。", release)
                            continueInstallation()
                        }
                    }
                }
            } else prefs.edit().remove("pending").apply()
        }
    }

    fun resumed(activity: Activity) {
        foreground = activity
        continueInstallation()
    }

    fun paused(activity: Activity) {
        if (foreground === activity) foreground = null
    }

    fun snapshot(): JSONObject {
        val s = state
        return JSONObject().put("phase", s.phase).put("message", s.message)
            .put("notes", s.release?.notes.orEmpty()).put("version", s.release?.version.orEmpty())
            .put("query", prefs.getString("query", "auto"))
            .put("download", prefs.getString("download", "auto"))
            .put("apiMirrors", JSONArray(UpdateCheck.apiMirrors))
            .put("downloadSources", JSONArray(UpdateCheck.downloadSourceNames))
    }

    fun select(query: String, download: String) {
        require((query in listOf("auto", "mirror", "github") || query in UpdateCheck.apiMirrors) &&
            (download == "auto" || download in UpdateCheck.downloadSourceNames))
        check(!busy()) { "请等待当前操作完成" }
        if (query != prefs.getString("query", "auto")) {
            prefs.edit().remove("pending").apply()
            state = State()
        }
        prefs.edit().putString("query", query).putString("download", download).apply()
    }

    private fun busy() = state.phase == "checking" || state.phase in listOf("downloading", "queued", "permission")

    fun check() {
        if (busy()) return
        prefs.edit().remove("pending").apply()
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
        val source = prefs.getString("download", "auto").orEmpty()
        state = State("downloading", if (source == "auto") "正在检测各下载源的响应速度…" else "正在连接下载源…", release)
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
                when (result) {
                    is UpdateInstaller.Download.Ready -> main.post {
                        savePending(release, "queued")
                        state = State("queued", "校验通过，准备打开系统安装器…", release)
                        continueInstallation()
                    }
                    is UpdateInstaller.Download.Failed -> state = previous.copy(message = result.message)
                }
            } catch (e: Exception) { state = previous.copy(message = e.localizedMessage ?: "下载失败，请重试") }
        }
    }

    fun install(activity: Activity) {
        val release = state.release ?: return
        if (state.phase != "ready" || foreground !== activity) return
        state = State("queued", "准备安装…", release)
        continueInstallation()
    }

    /** Only a resumed Home can open system UI. Consume each pending launch before leaving Home. */
    private fun continueInstallation() {
        val activity = foreground ?: return
        if (activity.isFinishing || activity.isDestroyed) return
        val s = state
        val release = s.release ?: return
        if (s.phase !in listOf("queued", "permission")) return
        val file = UpdateInstaller.cachedFile(context, release.version)
        if (!file.isFile) {
            prefs.edit().remove("pending").apply()
            state = State("available", "系统已清理缓存，请重新下载。", release)
            return
        }
        if (!UpdateInstaller.canInstall(activity)) {
            if (s.phase == "queued") {
                savePending(release, "permission")
                state = s.copy(phase = "permission", message = "允许智理安装应用，返回后将自动继续。")
                if (UpdateInstaller.openInstallSettings(activity)) return
            }
            savePending(release, "ready")
            state = s.copy(phase = "ready", message = "需要安装权限，可点「继续安装」重试。")
            return
        }
        savePending(release, "ready")
        val opened = UpdateInstaller.install(activity, file)
        state = s.copy(phase = "ready", message = if (opened) "已打开系统安装器。取消后可继续安装。"
            else "无法打开系统安装器，请检查系统设置后重试。")
    }
}
