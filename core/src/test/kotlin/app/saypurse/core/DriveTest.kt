package app.saypurse.core

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DriveTest {
    private val server = MockWebServer().apply { start() }
    private val drive = DriveAppFolder("tok", server.url("/").toString().trimEnd('/'))

    @AfterTest
    fun stop() = server.shutdown()

    @Test
    fun `find looks only in the app folder and returns the newest backup`() {
        server.enqueue(MockResponse().setBody("""{"files":[{"id":"f1","name":"saypurse-backup.json","modifiedTime":"2026-12-06T09:30:00.000Z","size":"120"}]}"""))
        val found = drive.find()!!
        assertEquals("f1", found.id)
        assertEquals("120", found.size)
        val req = server.takeRequest()
        assertEquals("Bearer tok", req.getHeader("Authorization"))
        assertTrue("spaces=appDataFolder" in req.path!!)
    }

    @Test
    fun `find returns null when there is no backup yet`() {
        server.enqueue(MockResponse().setBody("""{"files":[]}"""))
        assertNull(drive.find())
    }

    @Test
    fun `first upload creates the file inside the app folder`() {
        server.enqueue(MockResponse().setBody("""{"id":"new","name":"saypurse-backup.json"}"""))
        assertEquals("new", drive.upload("{}", existing = null).id)
        val req = server.takeRequest()
        assertEquals("POST", req.method)
        assertTrue("uploadType=multipart" in req.path!!)
        assertTrue(""""parents":["appDataFolder"]""" in req.body.readUtf8())
    }

    @Test
    fun `later uploads replace the same file`() {
        server.enqueue(MockResponse().setBody("""{"id":"f1"}"""))
        drive.upload("{\"a\":1}", existing = DriveAppFolder.Remote("f1"))
        val req = server.takeRequest()
        assertEquals("PATCH", req.method)
        assertTrue(req.path!!.startsWith("/upload/drive/v3/files/f1?uploadType=media"))
        assertEquals("{\"a\":1}", req.body.readUtf8())
    }

    @Test
    fun `an expired sign-in is reported as such`() {
        server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":{"code":401,"message":"Invalid Credentials"}}"""))
        val e = assertFailsWith<DriveError> { drive.find() }
        assertTrue(e.signInExpired)
        assertEquals("Invalid Credentials", e.message)
    }

    @Test
    fun `an empty phone is never uploaded over a real backup`() {
        val empty = BackupFile(
            exportedAt = "2026-12-06T10:00:00", owner = "", categories = listOf("Food"), sources = emptyList(),
            people = emptyList(), aliases = emptyList(), entries = emptyList(),
        )
        assertFalse(empty.worthUploading())
        assertTrue(empty.copy(people = listOf(BackupFile.Person(1, "Rafi"))).worthUploading())
    }
}
