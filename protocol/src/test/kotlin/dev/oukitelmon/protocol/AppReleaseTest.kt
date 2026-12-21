package dev.oukitelmon.protocol

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AppReleaseTest {
    private fun release(tag: String = "v0.4.12", asset: String = "oukitel-monitor.apk", digest: String = "\"sha256:ABCD\"") = """
        {"tag_name":"$tag","body":"Нове\n","assets":[
          {"name":"notes.txt","size":3,"digest":null,"browser_download_url":"https://github.com/x/notes.txt"},
          {"name":"$asset","size":19163066,"digest":$digest,"browser_download_url":"https://github.com/x/$asset"}]}"""

    @Test fun readsReleaseWithApk() {
        assertEquals(
            AppRelease(12, "0.4.12", "Нове", "https://github.com/x/oukitel-monitor.apk", 19163066, "abcd"),
            AppRelease.parse(release()),
        )
    }

    @Test fun digestIsOptional() = assertNull(AppRelease.parse(release(digest = "null"))!!.sha256)

    @Test fun ignoresWhatCannotBeInstalled() {
        assertNull(AppRelease.parse(release(tag = "test")))
        assertNull(AppRelease.parse(release(asset = "source.zip")))
        assertNull(AppRelease.parse("""{"message":"Not Found","status":"404"}"""))
        assertNull(AppRelease.parse("<html>"))
    }
}
