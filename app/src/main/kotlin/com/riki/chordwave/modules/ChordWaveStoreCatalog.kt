// chordwave's own module store: the catalog the owner publishes from the admin page, read live so new modules appear without an app update

package com.riki.chordwave.modules

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** one downloadable module in chordwave's store catalog */
data class StoreModule(
    val id: String,
    val title: String,
    val description: String,
    val version: String,
    /** absolute https link to the module zip */
    val fileUrl: String,
    /** absolute https links to its screenshots, shown as a swipeable gallery on its card; empty when the catalog lists none */
    val screenshotUrls: List<String>,
    /** absolute https link to the module's own icon picture, null while the catalog lists none (the first screenshot stands in) */
    val iconUrl: String?,
    /** the shelf the owner put it on from the admin page, empty while it has none */
    val category: String,
    val sizeBytes: Long,
    /** hex sha256 of the zip, checked before the module is handed to the installer */
    val sha256: String,
    val uploadedAt: String,
    /** when the entry last changed on the admin page, empty while it never has */
    val updatedAt: String,
) {
    /** the first screenshot, used for the card's logo art */
    val screenshotUrl: String? get() = screenshotUrls.firstOrNull()
}

@Singleton
class ChordWaveStoreCatalog @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val client by lazy {
        OkHttpClient.Builder()
            .dispatcher(com.riki.chordwave.utils.AppProxy.dispatcher)
            .connectionPool(com.riki.chordwave.utils.AppProxy.connectionPool)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    suspend fun load(): Result<List<StoreModule>> = withContext(Dispatchers.IO) {
        runCatching {
            val text = client.newCall(Request.Builder().url(CatalogUrl).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                response.body.string()
            }
            val array = JSONArray(text)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val file = item.optString("file").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                StoreModule(
                    id = item.optString("id").ifBlank { file },
                    title = item.optString("title").ifBlank { file },
                    description = item.optString("description"),
                    version = item.optString("version"),
                    fileUrl = resolve(file),
                    screenshotUrls = screenshotsOf(item),
                    iconUrl = item.optString("icon").takeIf { it.isNotBlank() }?.let(::resolve),
                    category = item.optString("category").trim(),
                    sizeBytes = item.optLong("size_bytes"),
                    sha256 = item.optString("sha256").lowercase(),
                    uploadedAt = item.optString("uploaded_at"),
                    updatedAt = item.optString("updated_at"),
                )
            }
        }
    }

    /** downloads [module]'s zip into the cache, reporting 0f..1f progress, and only keeps it when its sha256 matches the catalog */
    suspend fun download(module: StoreModule, onProgress: (Float) -> Unit): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "store_downloads").apply { mkdirs() }
            val target = File(dir, module.id.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".zip")
            val digest = MessageDigest.getInstance("SHA-256")
            client.newCall(Request.Builder().url(module.fileUrl).build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                val body = response.body
                val total = body.contentLength().takeIf { it > 0 } ?: module.sizeBytes
                var done = 0L
                body.byteStream().use { input ->
                    target.outputStream().use { out ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            out.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            done += read
                            if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                        }
                    }
                }
            }
            if (module.sha256.isNotBlank()) {
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (actual != module.sha256) {
                    target.delete()
                    throw HashMismatchException()
                }
            }
            target
        }
    }

    class HashMismatchException : IOException("sha256 mismatch")

    /** the entry's screenshots: the `screenshots` array when the catalog lists one, else the older single `screenshot` */
    private fun screenshotsOf(item: org.json.JSONObject): List<String> {
        val array = item.optJSONArray("screenshots")
        if (array != null && array.length() > 0) {
            val shots = (0 until array.length()).mapNotNull { index ->
                array.optString(index).takeIf { it.isNotBlank() }?.let(::resolve)
            }
            if (shots.isNotEmpty()) return shots
        }
        return listOfNotNull(item.optString("screenshot").takeIf { it.isNotBlank() }?.let(::resolve))
    }

    private fun resolve(path: String): String = when {
        path.startsWith("https://") -> path
        path.startsWith("/") -> "https://chordwave.tonvix.my.id$path"
        else -> BaseUrl + path
    }

    private companion object {
        const val BaseUrl = "https://chordwave.tonvix.my.id/modules/"
        const val CatalogUrl = BaseUrl + "catalog.json"
    }
}
