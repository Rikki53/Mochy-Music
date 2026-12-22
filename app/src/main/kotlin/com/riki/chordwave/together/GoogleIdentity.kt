// who listen together says you are: the google account signed in to the app, name and picture only

package com.riki.chordwave.together

import android.content.Context
import com.riki.chordwave.backend.CatalogBackend
import com.riki.chordwave.constants.AccountChannelHandleKey
import com.riki.chordwave.constants.AccountNameKey
import com.riki.chordwave.constants.InnerTubeCookieKey
import com.riki.chordwave.utils.dataStore
import kotlinx.coroutines.flow.first

/** Display identity for a room. Never carries the google cookie or any token. */
data class GoogleIdentity(
    val name: String,
    val handle: String?,
    val avatar: String?,
)

object GoogleIdentityLoader {

    /** The signed-in google identity, or null when nobody is signed in to the app. */
    suspend fun load(context: Context): GoogleIdentity? {
        val prefs = context.dataStore.data.first()
        val cookie = prefs[InnerTubeCookieKey].orEmpty()
        if (cookie.isBlank()) return null
        // the avatar only comes from the live account info; the saved name and handle cover offline starts
        CatalogBackend.cookie = cookie
        val info = CatalogBackend.accountInfo().getOrNull()
        val name = info?.name?.takeIf { it.isNotBlank() }
            ?: prefs[AccountNameKey]?.takeIf { it.isNotBlank() }
            ?: return null
        val handle = (info?.channelHandle ?: prefs[AccountChannelHandleKey])
            ?.trim()?.removePrefix("@")?.takeIf { it.isNotBlank() }
        return GoogleIdentity(name = name, handle = handle, avatar = info?.thumbnailUrl)
    }
}
