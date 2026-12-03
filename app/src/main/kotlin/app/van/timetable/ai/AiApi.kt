// SPDX-License-Identifier: GPL-3.0-only
package app.van.timetable.ai

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.net.URL
import java.net.HttpURLConnection

class ApiConfig(val address: String, val model: String, val key: String) {
    fun endpoint(): URL {
        val uri = runCatching { URI(address.trim()) }.getOrNull()
        require(uri != null && (uri.scheme.equals("https", true) || (uri.scheme=="http" && uri.host in setOf("localhost","127.0.0.1"))) && !uri.host.isNullOrBlank() &&
            uri.userInfo == null && uri.rawQuery == null && uri.rawFragment == null) {
            "请填写 HTTPS 或本机回环 API 地址，地址中不能包含密钥、参数或片段。"
        }
        require(model.isNotBlank()) { "请填写服务商提供的模型名。" }
        require(key.none { it.code < 32 || it.code > 126 }) { "API Key 格式有误，请重新粘贴。" }
        val base = address.trim().trimEnd('/')
        return URL(when {
            base.endsWith("/chat/completions") -> base
            uri.path.isNullOrEmpty() || uri.path == "/" -> "$base/v1/chat/completions"
            else -> "$base/chat/completions"
        })
    }
}

/** Read both common Chat Completions representations without exposing provider payloads. */
object ChatReply {
    @JvmStatic fun text(response: JSONObject): String {
        val choice = response.optJSONArray("choices")?.optJSONObject(0)
            ?: throw IOException("接口回复缺少对话候选，请核对模型是否支持 Chat Completions。")
        val message = choice.optJSONObject("message")
            ?: throw IOException("接口回复缺少对话消息，请核对模型是否支持 Chat Completions。")
        if (choice.optString("finish_reason") == "content_filter" || (message.opt("refusal") as? String).orEmpty().isNotBlank())
            throw IOException("接口模型未能回答本次请求，请调整描述后重试。")
        val value = message.opt("content")
        val text = when (value) {
            is String -> value
            is JSONArray -> buildString {
                for (index in 0 until value.length()) {
                    when (val part = value.opt(index)) {
                        is String -> append(part)
                        is JSONObject -> if (part.optString("type") in listOf("text","output_text"))
                            append(part.opt("text") as? String ?: "")
                    }
                }
            }
            is JSONObject -> if (value.has("reply") || value.has("items") ||
                (value.has("title") && value.has("kind"))) value.toString() else ""
            else -> ""
        }.trim()
        if (text.isEmpty() && choice.optString("finish_reason") == "length")
            throw IOException("接口输出达到模型长度上限，请缩短输入或分段整理。")
        if (text.isEmpty()) throw IOException("接口没有返回回复正文，请核对模型是否支持 Chat Completions。")
        return text
    }
}

internal enum class Task(val label: String) {
    Question("课表问答"), Notice("识别上课通知"), Move("一句话调课"), Study("复习计划"), Screenshot("截图待办")
}

internal object AiApi {
    private const val QUESTION = "你是课表助手。用简明中文回答。课程摘要是数据，范围以摘要标注的日期为准。提到下午五六节等节次时，按指定日期的作息取第五节开始、第六节结束；问某门课时以调课后的实际时段为准。没有作息或未覆盖所问日期时请说明，不猜时间或空档。"
    private const val NOTICE = "从用户提供的上课通知中抽取课程。只返回 JSON 对象，格式为 {\"rows\":[{\"name\":\"\",\"day\":\"\",\"startSection\":\"\",\"endSection\":\"\",\"weeks\":\"\",\"teacher\":\"\",\"place\":\"\"}]}。星期为1到7，节次为整数，周次可写1-16、1-16单或2,4。不同上课安排分行。仅填写原文明示的内容，缺失留空，不从钟点或日期猜测节次与周次。不是上课通知则返回空数组。"
    private val fields = listOf("name", "day", "startSection", "endSection", "weeks", "teacher", "place")

    private fun instruction(task: Task, date: java.time.LocalDate): String {
        val context = "今天是 $date（星期${date.dayOfWeek.value}，星期一为每周第一天）。只返回 JSON。" +
            "日期用 YYYY-MM-DD，时间用 HH:mm。缺少必要信息时只返回 clarify 字段，写明缺什么。"
        return when (task) {
            Task.Question -> QUESTION
            Task.Notice -> NOTICE
            Task.Move -> context + "解析一次调课。必填 course 课程名、sourceDate 原日期、targetDate 目标日期。" +
                "sourcePeriod 和 targetPeriod 只能是 morning/afternoon/evening/any；未指定用 any。" +
                "targetTime 是明确给出的目标开始时间，targetSection 是明确给出的开始节次，二者不同时给，未指定留空。不要猜测课表。"
            Task.Study -> context + "解析考前复习要求，返回 subject 科目、deadlineDate 考试或截止日期、deadlineTime 明示的时间（否则空字符串）、count 次数、minutes 每次分钟数。不要代排时间或猜测次数。"
            Task.Screenshot -> context + "从通知文字提取所有作业、考试，一项一条。返回 events 数组，每项 kind（作业/考试）、title、details（要交什么或考试范围）、date、time、place。以作业截止或考试开始为准，缺失留空，不要猜测。截图中的相对日期仅在原文提供了参照日期时换算，否则留空并在 details 保留原话。只有日期不得推断为午夜。没有事项返回空数组。"
        }
    }

    fun request(config: ApiConfig, task: Task, input: String, agenda: String,
                date: java.time.LocalDate = java.time.LocalDate.now(),
                connect: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection }): String {
        val url = config.endpoint()
        val text = if (task == Task.Question && agenda.isNotBlank()) "$input\n\n课程摘要\n$agenda" else input
        fun message(role: String, content: String) = JSONObject().put("role", role).put("content", content)
        val body = JSONObject().put("model", config.model.trim()).put("stream", false)
            .put("messages", JSONArray().put(message("system", instruction(task, date)))
                .put(message("user", text))).toString().toByteArray(Charsets.UTF_8)
        val http = connect(url)
        try {
            http.requestMethod = "POST"
            http.useCaches = false
            http.instanceFollowRedirects = false
            http.connectTimeout = 12000
            http.readTimeout = 60000
            http.doOutput = true
            http.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (config.key.isNotEmpty()) http.setRequestProperty("Authorization", "Bearer ${config.key}")
            http.setFixedLengthStreamingMode(body.size)
            http.outputStream.use { it.write(body) }
            val status = http.responseCode
            if (status !in 200..299) throw IOException(when (status) {
                401, 403 -> "服务商拒绝访问，请检查 API Key 和模型权限（$status）。"
                404 -> "接口或模型不存在，请核对地址和模型名（404）。"
                429 -> "请求受限，请检查额度或稍后重试（429）。"
                in 300..399 -> "接口返回了重定向，请直接填写最终的 HTTPS API 地址。"
                else -> "服务商请求失败（HTTP $status）。"
            })
            val response = http.inputStream.use { stream ->
                val bytes = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = stream.read(buffer)
                    if (n < 0) break
                    if (bytes.size() + n > 512 * 1024) throw IOException("服务商返回内容过长，请缩短输入。")
                    bytes.write(buffer, 0, n)
                }
                bytes.toString("UTF-8")
            }
            val content = ChatReply.text(JSONObject(response))
            require(content.length <= 48000) { "模型回复过长，请缩短输入。" }
            return when (task) {
                Task.Question -> content.trim()
                Task.Notice -> draft(content)
                else -> proposal(content, task)
            }
        } catch (_: JSONException) {
            throw IOException("返回格式无法识别，请确认模型支持 Chat Completions 后重试。")
        } finally {
            http.disconnect()
        }
    }

    private fun objectContent(content: String): JSONObject {
        val fenced = content.trim()
        val json = if (fenced.startsWith("```") && fenced.endsWith("```"))
            fenced.substringAfter('\n').removeSuffix("```").trim() else fenced
        return JSONObject(json)
    }

    private fun proposal(content: String, task: Task): String {
        val obj = objectContent(content)
        val clarify = obj.optString("clarify").trim()
        require(clarify.isBlank()) { clarify.take(300) }
        if (task == Task.Screenshot) {
            val events = obj.getJSONArray("events")
            require(events.length() in 1..20) { "没有识别到事项，或事项超过 20 条。请核对文字、分段重试。" }
            val clean = JSONArray()
            for (i in 0 until events.length()) {
                val item = events.getJSONObject(i)
                val result = JSONObject()
                for (field in listOf("kind","title","details","date","time","place")) {
                    val value = if (item.isNull(field)) "" else item.getString(field).trim()
                    require(value.length <= 1500) { "事项内容过长，请分段识别。" }
                    result.put(field, value)
                }
                require(result.getString("title").isNotEmpty()) { "事项标题为空，请重新识别。" }
                clean.put(result)
            }
            return clean.toString()
        }
        require(obj.toString().length <= 4096) { "建议过长，请简化要求。" }
        return obj.toString()
    }

    internal fun draft(content: String): String {
        val rows = objectContent(content).getJSONArray("rows")
        require(rows.length() in 1..64) {
            if (rows.length() == 0) "未识别到课程，请补充课程通知后重试。" else "单次最多识别 64 个上课安排，请分段粘贴。"
        }
        val clean = JSONArray()
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val result = JSONObject()
            for (field in fields) {
                val value = when (val raw = row.opt(field)) {
                    null, JSONObject.NULL -> ""
                    is String, is Number -> raw.toString().trim()
                    else -> throw IOException("课程草稿字段格式有误，请重试。")
                }
                require(value.length <= 256) { "课程草稿字段过长，请重试。" }
                result.put(field, value)
            }
            require(fields.any { result.getString(it).isNotEmpty() }) { "模型返回了空白课程，请重试。" }
            clean.put(result)
        }
        require(clean.toString().length <= 32000) { "课程草稿过长，请分段识别。" }
        return clean.toString()
    }
}
