// SPDX-License-Identifier: GPL-3.0-only
package app.van.timetable.system

import android.content.Intent
import app.van.timetable.domain.DocumentCourseRow
import app.van.timetable.domain.DocumentRecognition
import org.json.JSONArray

internal object AssistantDraft {
    fun readDraft(data: Intent): DocumentSource {
        val notice = data.getStringExtra("notice").orEmpty()
        val json = data.getStringExtra("rows").orEmpty()
        require(notice.length in 1..8000 && json.length in 1..32000)
        val array = JSONArray(json)
        require(array.length() in 1..64)
        val rows = List(array.length()) { index ->
            val row = array.getJSONObject(index)
            fun field(name: String) = row.getString(name).also { require(it.length <= 256) }
            DocumentCourseRow(name = field("name"), day = field("day"), startSection = field("startSection"),
                endSection = field("endSection"), weeks = field("weeks"), teacher = field("teacher"), place = field("place"))
        }
        val page = DocumentRecognition("上课通知", rows, "", notice, emptyList(), 0)
        return DocumentSource("上课通知", "AI 通知", listOf(page))
    }
}
