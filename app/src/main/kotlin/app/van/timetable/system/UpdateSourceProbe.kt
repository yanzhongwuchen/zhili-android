// SPDX-License-Identifier: GPL-3.0-only
package app.van.timetable.system

import app.van.timetable.domain.ApkAsset
import java.io.DataInputStream
import java.io.IOException
import java.net.URL
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.HttpsURLConnection

/** Deliver responses in completion order. A dead route must not hold up a working one. */
internal fun <T> firstResponsive(
    sources: List<String>,
    timeoutMs: Long,
    request: (String) -> T?,
    accept: (T) -> Boolean = { true },
): T? {
    val workers = Executors.newFixedThreadPool(sources.size)
    val completed = ExecutorCompletionService<T?>(workers)
    val end = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(timeoutMs)
    try {
        sources.forEach { source ->
            completed.submit { try { request(source) } catch (_: IOException) { null } }
        }
        repeat(sources.size) {
            val next = completed.poll((end - System.nanoTime()).coerceAtLeast(0), TimeUnit.NANOSECONDS)
                ?: return null
            val result = next.get()
            if (result != null && accept(result)) return result
        }
        return null
    } finally {
        workers.shutdownNow()
    }
}

internal fun probeApk(source: String, asset: ApkAsset): String? {
    val total = asset.size ?: return null
    val count = minOf(16 * 1024L, total).toInt()
    if (count < 4) return null
    val conn = URL(source).openConnection() as HttpsURLConnection
    try {
        conn.connectTimeout = 3000
        conn.readTimeout = 3000
        conn.useCaches = false
        conn.setRequestProperty("Range", "bytes=0-${count - 1}")
        conn.setRequestProperty("Accept", "application/octet-stream")
        conn.setRequestProperty("Accept-Encoding", "identity")
        conn.setRequestProperty("User-Agent", "Zhili-Android")
        when (conn.responseCode) {
            206 -> if (conn.getHeaderField("Content-Range") != "bytes 0-${count - 1}/$total") return null
            200 -> if (conn.contentLengthLong >= 0 && conn.contentLengthLong != total) return null
            else -> return null
        }
        val sample = ByteArray(count)
        DataInputStream(conn.inputStream).use { it.readFully(sample) }
        return source.takeIf { sample[0] == 0x50.toByte() && sample[1] == 0x4b.toByte() &&
            sample[2] == 3.toByte() && sample[3] == 4.toByte() }
    } finally {
        conn.disconnect()
    }
}
