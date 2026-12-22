// DropboxCloud.kt

package com.riki.chordwave.backup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.time.Instant
import timber.log.Timber

/** backups in the backup folder inside mochy's app folder on dropbox (apps/<app name>/backup), the only folder the app can see */
internal class DropboxCloud(private val session: OAuthSession) : BackupCloud {
    // dropbox takes at most 150 mb in one request, so every backup goes up in pieces through an upload session
    override suspend fun upload(file: File, name: String, onProgress: (Float) -> Unit) {
        ensureBackupFolder()
        val size = file.length()
        val report = { sent: Long -> onProgress((sent.toDouble() / size).toFloat().coerceIn(0f, 1f)) }
        var sessionId = ""
        var offset = 0L
        while (offset < size) {
            val length = minOf(Chunk, size - offset)
            val body = FileSliceBody(file, offset, length, report)
            if (sessionId.isEmpty()) {
                val reply = content("upload_session/start", JSONObject().put("close", false), body)
                sessionId = JSONObject(reply).getString("session_id")
            } else {
                content("upload_session/append_v2", JSONObject().put("cursor", cursor(sessionId, offset)).put("close", false), body)
            }
            offset += length
        }
        val commit = JSONObject().put("path", "/backup/$name").put("mode", "add").put("autorename", true).put("mute", true)
        content("upload_session/finish", JSONObject().put("cursor", cursor(sessionId, size)).put("commit", commit), ByteArray(0).toRequestBody(CloudHttp.Binary))
    }

    override suspend fun list(): List<CloudBackupFile> {
        // ChordWave backups live in /backup; the app folder root can still hold
        // legacy root backups and a paired computer's drops, so both are listed
        val inBackupFolder = listFolder("/backup") { BackupNames.isBackup(it) }
        val inRoot = listFolder("") { BackupNames.isBackup(it) || it.startsWith("mochy-computer-") }
        return (inBackupFolder + inRoot).distinctBy { it.id }
    }

    private suspend fun listFolder(path: String, accept: (String) -> Boolean): List<CloudBackupFile> {
        val found = mutableListOf<CloudBackupFile>()
        var page = try {
            JSONObject(rpc("files/list_folder", JSONObject().put("path", path)))
        } catch (e: CloudException) {
            // the backup folder doesn't exist yet (no backup ever uploaded): no backups, not an error
            if (e.problem == CloudProblem.NotFound) return emptyList()
            throw e
        }
        while (true) {
            val entries = page.optJSONArray("entries")
            for (i in 0 until (entries?.length() ?: 0)) {
                val entry = entries!!.getJSONObject(i)
                if (entry.optString(".tag") != "file" || !accept(entry.optString("name"))) continue
                found += CloudBackupFile(
                    id = entry.getString("id"),
                    name = entry.getString("name"),
                    bytes = entry.optLong("size"),
                    modifiedAt = runCatching { Instant.parse(entry.optString("server_modified")).toEpochMilli() }.getOrDefault(0L),
                )
            }
            if (!page.optBoolean("has_more")) break
            page = JSONObject(rpc("files/list_folder/continue", JSONObject().put("cursor", page.getString("cursor"))))
        }
        return found
    }

    override suspend fun download(backup: CloudBackupFile, into: File, onProgress: (Float) -> Unit) {
        session.send { token ->
            Request.Builder()
                .url("$ContentApi/files/download")
                .header("Authorization", "Bearer $token")
                .header("Dropbox-API-Arg", JSONObject().put("path", backup.id).toString())
                .post(ByteArray(0).toRequestBody(null))
                .build()
        }.use { response ->
            // the body is read off the main thread: a restore started from a button runs there, and reading a body on it crashes
            withContext(Dispatchers.IO) {
                if (!response.isSuccessful) throw CloudException(problemOf(response.code, response.body.string()))
                response.saveTo(into, backup.bytes, onProgress)
            }
        }
    }

    override suspend fun delete(backup: CloudBackupFile) {
        rpc("files/delete_v2", JSONObject().put("path", backup.id))
    }

    // the backup folder may not exist until the first backup: make it inside the app folder, and carry on whether it was already there or not
    private suspend fun ensureBackupFolder() {
        runCatching {
            rpc("files/create_folder_v2", JSONObject().put("path", "/backup").put("autorename", false))
        }.onSuccess {
            Timber.tag("DropboxBackup").i("Backup folder /backup ready")
        }.onFailure {
            Timber.tag("DropboxBackup").w(it, "Could not make backup folder /backup, upload will try anyway")
        }
    }

    // the calls that take json and answer json
    private suspend fun rpc(path: String, args: JSONObject): String {
        val reply = session.text { token ->
            Request.Builder()
                .url("$Api/$path")
                .header("Authorization", "Bearer $token")
                .post(args.toString().toRequestBody(CloudHttp.Json))
                .build()
        }
        if (!reply.ok) throw CloudException(problemOf(reply.code, reply.body))
        return reply.body
    }

    // the calls that carry file bytes, with their arguments in a header instead
    private suspend fun content(path: String, args: JSONObject, body: RequestBody): String {
        val reply = session.text { token ->
            Request.Builder()
                .url("$ContentApi/$path")
                .header("Authorization", "Bearer $token")
                .header("Dropbox-API-Arg", args.toString())
                .post(body)
                .build()
        }
        if (!reply.ok) {
            // the raw answer, so a failed upload says exactly which step and why instead of just NotFound
            Timber.tag("DropboxBackup").w("Dropbox $path failed: HTTP ${reply.code}, body: ${reply.body}")
            throw CloudException(problemOf(reply.code, reply.body))
        }
        return reply.body
    }

    private fun cursor(sessionId: String, offset: Long) = JSONObject().put("session_id", sessionId).put("offset", offset)

    // dropbox answers most trouble with 409 and says what it was in the body
    private fun problemOf(code: Int, body: String): CloudProblem = when {
        code == 409 && "insufficient_space" in body -> CloudProblem.Full
        code == 409 && "not_found" in body -> CloudProblem.NotFound
        code == 409 -> CloudProblem.Busy
        else -> CloudHttp.problemOf(code)
    }

    private companion object {
        const val Api = "https://api.dropboxapi.com/2"
        const val ContentApi = "https://content.dropboxapi.com/2"
        const val Chunk = 32L * 1024 * 1024
    }
}
