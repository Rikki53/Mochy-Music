// the listen 2gather servers this phone knows: ChordWave's own plus any you add, and whether each one answers

package com.riki.chordwave.together

import android.content.Context
import androidx.core.content.edit
import com.riki.chordwave.utils.AppProxy
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class ServerHealth(
    val name: String = "",
    val protocol: Int = 0,
    val mode: String = "rooms",
    val needsPassword: Boolean = false,
    val maxRoomSize: Int = 6,
    val officialOnly: Boolean = false,
    val appVerified: Boolean = true,
)

sealed interface ServerCheck {
    data class Ready(val health: ServerHealth) : ServerCheck

    data object Blocked : ServerCheck

    data object Unreachable : ServerCheck
}

@Singleton
class TogetherServers @Inject constructor(@ApplicationContext private val context: Context) {
    private val prefs = context.getSharedPreferences("together", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    // the pill's health check gives up after three seconds, so a dead server turns red quickly
    private val client by lazy {
        OkHttpClient.Builder()
            .dispatcher(AppProxy.dispatcher)
            .connectionPool(AppProxy.connectionPool)
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(3, TimeUnit.SECONDS)
            .build()
    }

    // the old official server is gone: a saved pick or list entry pointing at it moves to the ChordWave default
    private val migratedSaved = saved().filterNot { it in LegacyOfficial }
    private val _servers = MutableStateFlow(listOf(Default) + migratedSaved)
    val servers: StateFlow<List<String>> = _servers.asStateFlow()

    private val _selected = MutableStateFlow(
        prefs.getString(SelectedKey, null)?.takeIf { it in _servers.value } ?: Default,
    )

    init {
        if (migratedSaved.size != saved().size || prefs.getString(SelectedKey, null) in LegacyOfficial) {
            prefs.edit {
                putString(ServersKey, JSONArray(migratedSaved).toString())
                putString(SelectedKey, _selected.value)
            }
        }
    }
    val selected: StateFlow<String> = _selected.asStateFlow()

    fun select(url: String) {
        _selected.value = url
        prefs.edit { putString(SelectedKey, url) }
    }

    /** Adds a server from what was typed (with or without https:// and /l2g) and picks it; null when it isn't an address. */
    fun add(typed: String): String? {
        val url = normalize(typed) ?: return null
        if (url !in _servers.value) {
            _servers.value = _servers.value + url
            prefs.edit { putString(ServersKey, JSONArray(_servers.value.drop(1)).toString()) }
        }
        select(url)
        return url
    }

    fun remove(url: String) {
        if (url == Default) return
        _servers.value = _servers.value - url
        prefs.edit { putString(ServersKey, JSONArray(_servers.value.drop(1)).toString()) }
        if (_selected.value == url) select(Default)
    }

    // checks reachability; ChordWave's own server needs no signed request, unlike the old official one
    suspend fun check(url: String): ServerCheck = withContext(Dispatchers.IO) {
        val request = Request.Builder().url("$url/l2g/health").build()
        runCatching {
            client.newCall(request).execute().use { response ->
                if (response.code == 403) return@use ServerCheck.Blocked
                if (!response.isSuccessful) return@use ServerCheck.Unreachable
                val parsed = json.decodeFromString<ServerHealth>(response.body.string())
                if (parsed.protocol != ProtocolVersion) return@use ServerCheck.Unreachable
                ServerCheck.Ready(parsed)
            }
        }.getOrElse { ServerCheck.Unreachable }
    }

    /** Null when the server can't be reached, blocks forks, or speaks a different protocol. */
    suspend fun health(url: String): ServerHealth? = (check(url) as? ServerCheck.Ready)?.health

    private fun saved(): List<String> = runCatching {
        val array = JSONArray(prefs.getString(ServersKey, "[]"))
        (0 until array.length()).map { array.getString(it) }
    }.getOrDefault(emptyList())

    companion object {
        // TODO(deploy): fill in the real ChordWave listen together server URL once it is deployed
        const val Default = "https://chordwave-l2g.example.workers.dev"
        // the removed upstream official server, only kept here so saved picks migrate off it
        private val LegacyOfficial = setOf("https://mochy.fun", "http://mochy.fun", "https://www.mochy.fun")
        const val ProtocolVersion = 1
        private const val ServersKey = "servers"
        private const val SelectedKey = "selected"

        /** How the pill shows a server: its address with /l2g, like the mockup. */
        fun label(url: String) = "$url/l2g"

        fun normalize(typed: String): String? {
            var text = typed.trim().removeSuffix("/").removeSuffix("/l2g").removeSuffix("/")
            if (text.isEmpty() || text.any(Char::isWhitespace)) return null
            if (!text.startsWith("http://") && !text.startsWith("https://")) text = "https://$text"
            return runCatching { java.net.URI(text) }.getOrNull()?.takeIf { !it.host.isNullOrBlank() }?.let { text }
        }
    }
}
