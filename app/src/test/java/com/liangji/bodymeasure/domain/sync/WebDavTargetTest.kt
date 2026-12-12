package com.liangji.bodymeasure.domain.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WebDavTargetTest {
    @Test
    fun `encodes chinese folder and file names`() {
        assertEquals(
            "https://dav.example.com/dav/%E8%BA%AB%E8%AF%AD/%E8%BA%AB%E8%AF%AD%E5%A4%87%E4%BB%BD.json",
            WebDavTarget.resolve("https://dav.example.com/dav/身语", "身语备份.json"),
        )
    }

    @Test
    fun `tolerates trailing slash and extra spaces`() {
        val expected = "https://dav.example.com/dav/%E8%BA%AB%E8%AF%AD/%E5%A4%87%E4%BB%BD.json"
        assertEquals(expected, WebDavTarget.resolve("https://dav.example.com/dav/身语/", " 备份.json "))
    }

    @Test
    fun `keeps port and adds file at root when path is missing`() {
        assertEquals(
            "https://dav.example.com:8443/%E8%BA%AB%E8%AF%AD%E5%A4%87%E4%BB%BD.json",
            WebDavTarget.resolve("https://dav.example.com:8443", "身语备份.json"),
        )
    }

    @Test
    fun `keeps already safe characters untouched`() {
        assertEquals(
            "https://dav.example.com/dav/a-b_c.d~e/backup.json",
            WebDavTarget.resolve("https://dav.example.com/dav/a-b_c.d~e", "backup.json"),
        )
    }

    @Test
    fun `resolves a plaintext lan endpoint and marks it unencrypted`() {
        assertEquals(
            "http://192.168.1.8:5005/dav/%E8%BA%AB%E8%AF%AD/%E8%BA%AB%E8%AF%AD%E5%A4%87%E4%BB%BD.json",
            WebDavTarget.resolve("http://192.168.1.8:5005/dav/身语", "身语备份.json"),
        )
        assertTrue(WebDavTarget.isPlainHttp(" http://192.168.1.8:5005/dav "))
        assertFalse(WebDavTarget.isPlainHttp("https://dav.example.com/dav"))
        assertFalse(WebDavTarget.isPlainHttp("dav.example.com/dav"))
    }

    @Test
    fun `rejects endpoints that are not a plain webdav url`() {
        assertNull(WebDavTarget.resolve("", "backup.json"))
        assertNull(WebDavTarget.resolve("dav.example.com/dav", "backup.json"))
        assertNull(WebDavTarget.resolve("ftp://dav.example.com/dav", "backup.json"))
        assertNull(WebDavTarget.resolve("https://user:pw@dav.example.com/dav", "backup.json"))
        assertNull(WebDavTarget.resolve("https://dav example.com/dav", "backup.json"))
        assertNull(WebDavTarget.resolve("https://", "backup.json"))
    }
}
