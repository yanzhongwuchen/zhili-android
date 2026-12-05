package app.shiyu.journal

import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class JournalReleasesTest {
    private val repo = "https://github.com/vanvan-program/zhili-android/releases"
    private fun release(version: String) = """
        {"tag_name":"v$version","html_url":"$repo/tag/v$version","assets":[{
          "name":"zhili-$version.apk","size":1234,"digest":"sha256:${"ab".repeat(32)}",
          "browser_download_url":"$repo/download/v$version/zhili-$version.apk"}]}
    """.trimIndent()

    @Test fun githubMarkdownReachesSettingsVerbatim() {
        val notes = "    preformatted\n\n- one\n  - two\n\n~~~html\n<p>sample</p>\n~~~\n"
        val raw = release("1.2.7").replace("\"assets\"", "\"body\":\"" + notes.replace("\n", "\\n") + "\",\"assets\"")
        val found = JournalReleases.latest("1.2.7", "github") { raw }
        assertEquals(notes, found.release.notes)
    }

    @Test fun officialFailureFallsBackToMirror() {
        val found = JournalReleases.latest("1.1.3", "auto") { url ->
            if (!url.startsWith("https://cdn.gh-proxy.org/")) throw IOException("timeout")
            release("1.1.4")
        }
        assertEquals("cdn.gh-proxy.org", found.source)
        assertEquals("1.1.4", found.release.version)
    }

    @Test fun laggingMirrorChecksOfficialBeforeReportingCurrent() {
        val found = JournalReleases.latest("1.1.3", "mirror") { url ->
            release(if (url.startsWith("https://gh-proxy.com/")) "1.1.2" else "1.1.4")
        }
        assertEquals("1.1.4", found.release.version)
        assertFalse(found.mirrorOnly)
    }

    @Test fun staleMirrorCannotConfirmLatestWhenOfficialUnavailable() {
        val found = JournalReleases.latest("1.1.4", "mirror") { url ->
            if (!url.startsWith("https://gh-proxy.com/")) throw IOException("offline")
            release("1.1.3")
        }
        assertTrue(found.mirrorOnly)
    }

    @Test fun directOnlyRejectsInvalidAssetsAndPrereleases() {
        val valid = release("1.1.4")
        for (invalid in listOf(valid.replace("$repo/download", "https://example.org/download"),
                valid.replace("sha256:", "wrong-"), valid.replace("\"tag_name\"", "\"prerelease\":true,\"tag_name\""))) {
            var calls = 0
            assertThrows(IOException::class.java) {
                JournalReleases.latest("1.1.3", "github") { calls++; invalid }
            }
            assertEquals(1, calls)
        }
    }

    @Test fun architectureSelectionUsesVerifiedAssetsAndRetainsUniversalFallback() {
        val universal=release("1.2.3")
        val extra=universal.substringAfter("\"assets\":[").substringBeforeLast("]").trim()
            .replace("zhili-1.2.3.apk","zhili-1.2.3-arm64.apk")
        val both=universal.replace("\"assets\":[","\"assets\":[$extra,")
        fun selected(arm64:Boolean,json:String)=JournalReleases.latest("1.2.2","github",arm64){json}.release.apk?.name
        assertEquals("zhili-1.2.3.apk",selected(false,both))
        assertEquals("zhili-1.2.3-arm64.apk",selected(true,both))
        assertEquals("zhili-1.2.3.apk",selected(true,universal))
        val published = both.replace("zhili-1.2.3-arm64.apk", "zhili-aarch64-1.2.3.apk")
        assertEquals("zhili-aarch64-1.2.3.apk", selected(true, published))
        val missingArmDigest = both.replaceFirst("\"digest\":", "\"unused\":")
        assertEquals("zhili-1.2.3.apk", selected(true, missingArmDigest))
        val armOnly = universal.replace("zhili-1.2.3.apk", "zhili-1.2.3-arm64.apk")
        assertThrows(IOException::class.java) { selected(false, armOnly) }
    }
}
