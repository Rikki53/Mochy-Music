// YouTubeAccountSwitch.kt

package com.riki.chordwave.importer

import android.content.Context
import androidx.datastore.preferences.core.edit
import com.riki.chordwave.App
import com.riki.chordwave.backend.CatalogBackend
import com.riki.chordwave.constants.AccountChannelHandleKey
import com.riki.chordwave.constants.AccountEmailKey
import com.riki.chordwave.constants.AccountNameKey
import com.riki.chordwave.constants.AuthUserKey
import com.riki.chordwave.constants.DataSyncIdKey
import com.riki.chordwave.constants.PageIdKey
import com.riki.chordwave.constants.YtAccountIsPremiumKey
import com.mochyy.mochymusic.module.catalog.CatalogAccount
import com.mochyy.mochymusic.module.catalog.extractBrandPageId
import com.mochyy.mochymusic.module.catalog.normalizeDataSyncId
import com.riki.chordwave.utils.dataStore

// moves the youtube session onto another channel the same login can act as, saved the way sign in saves it
object YouTubeAccountSwitch {
    suspend fun switchTo(context: Context, account: CatalogAccount) {
        val authUser = account.authUser?.trim()?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }
        val pageId = extractBrandPageId(account.pageId, account.dataSyncId)

        // the backend first, so the account details asked for below already come from the new channel
        authUser?.let { CatalogBackend.authUser = it }
        CatalogBackend.pageId = pageId
        CatalogBackend.dataSyncId = pageId ?: normalizeDataSyncId(account.dataSyncId)
        val info = CatalogBackend.accountInfo().getOrNull()

        context.dataStore.edit { settings ->
            authUser?.let { settings[AuthUserKey] = it }
            if (pageId != null) settings[PageIdKey] = pageId else settings.remove(PageIdKey)
            account.dataSyncId?.let { settings[DataSyncIdKey] = it } ?: settings.remove(DataSyncIdKey)
            settings[AccountNameKey] = info?.name ?: account.name
            settings[AccountEmailKey] = info?.email ?: account.email.orEmpty()
            settings[AccountChannelHandleKey] = info?.channelHandle ?: account.handle.orEmpty()
            info?.isPremium?.let { settings[YtAccountIsPremiumKey] = it } ?: settings.remove(YtAccountIsPremiumKey)
        }
        App.forgetYouTubeSyncState(context)
    }
}
