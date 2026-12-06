package app.saypurse.core

import kotlinx.serialization.Serializable
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException

/**
 * The Owner's Google Drive app folder: a hidden folder that only Saypurse can see, holding one
 * Backup file. It needs only the `drive.appdata` permission, so Saypurse can't read anything
 * else in the Owner's Drive. [token] is a short-lived OAuth access token from Google sign-in.
 */
class DriveAppFolder(private val token: String, private val base: String = "https://www.googleapis.com") {

    /** The Backup file in the app folder. [modifiedTime] is RFC 3339, e.g. 2026-12-06T09:30:00.000Z. */
    @Serializable
    data class Remote(val id: String, val name: String = "", val modifiedTime: String = "", val size: String = "")

    @Serializable
    private data class FileList(val files: List<Remote> = emptyList())

    @Serializable
    private data class About(val user: User? = null) {
        @Serializable
        data class User(val emailAddress: String? = null)
    }

    /** The newest Backup in the app folder, or null when there is none yet. */
    fun find(): Remote? {
        val url = "$base/drive/v3/files?spaces=appDataFolder&orderBy=modifiedTime%20desc&pageSize=1" +
            "&q=name%3D'$FILE_NAME'%20and%20trashed%3Dfalse&fields=files(id,name,modifiedTime,size)"
        return call(Request.Builder().url(url).get()) { json.decodeFromString(FileList.serializer(), it).files.firstOrNull() }
    }

    /** Writes [text] as the Backup: replaces [existing] when given, otherwise creates the file. */
    fun upload(text: String, existing: Remote?): Remote {
        val content = text.toRequestBody(JSON)
        val fields = "fields=id,name,modifiedTime,size"
        val req = if (existing != null) {
            Request.Builder().url("$base/upload/drive/v3/files/${existing.id}?uploadType=media&$fields").patch(content)
        } else {
            val meta = """{"name":"$FILE_NAME","parents":["appDataFolder"],"mimeType":"application/json"}""".toRequestBody(JSON)
            val body = MultipartBody.Builder().setType("multipart/related".toMediaType()).addPart(meta).addPart(content).build()
            Request.Builder().url("$base/upload/drive/v3/files?uploadType=multipart&$fields").post(body)
        }
        return call(req) { json.decodeFromString(Remote.serializer(), it) }
    }

    /** The Backup's text, ready for [decodeBackup]. */
    fun download(remote: Remote): String =
        call(Request.Builder().url("$base/drive/v3/files/${remote.id}?alt=media").get()) { it }

    /** The signed-in Google account's email, to show which Drive the Backups go to. */
    fun email(): String? = runCatching {
        call(Request.Builder().url("$base/drive/v3/about?fields=user(emailAddress)").get()) {
            json.decodeFromString(About.serializer(), it).user?.emailAddress
        }
    }.getOrNull()

    private fun <T> call(builder: Request.Builder, read: (String) -> T): T =
        http.newCall(builder.header("Authorization", "Bearer $token").header("User-Agent", USER_AGENT).build())
            .execute().use { resp -> read(resp.textOrThrow()) }

    private fun Response.textOrThrow(): String {
        val text = body?.string().orEmpty()
        if (!isSuccessful) throw DriveError(code, apiError(text) ?: "HTTP $code")
        return text
    }

    companion object {
        const val FILE_NAME = "saypurse-backup.json"
        private val JSON = "application/json; charset=utf-8".toMediaType()
    }
}

/** Drive said no. 401 means the sign-in ran out and must be asked for again; network trouble is an [IOException]. */
class DriveError(val code: Int, message: String) : IOException(message) {
    val signInExpired: Boolean get() = code == 401
}

/**
 * Whether a Backup is worth putting on Drive. A phone that was just set up has nothing yet, and
 * uploading that would replace the Owner's real Backup with an empty one before they restore it.
 */
fun BackupFile.worthUploading(): Boolean = entries.isNotEmpty() || people.isNotEmpty() || trips.isNotEmpty()
