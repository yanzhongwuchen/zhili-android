// SPDX-License-Identifier: GPL-3.0-only
package app.van.timetable.ai

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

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
