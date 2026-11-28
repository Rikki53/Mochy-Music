// BetterLyricsProvider.kt

package com.riki.chordwave.lyrics

import android.content.Context
import com.riki.chordwave.betterlyrics.BetterLyrics
import com.riki.chordwave.constants.EnableBetterLyricsKey
import com.riki.chordwave.utils.dataStore
import com.riki.chordwave.utils.get

object BetterLyricsProvider : LyricsProvider {
    override val name = "BetterLyrics"

    override fun isEnabled(context: Context): Boolean = context.dataStore[EnableBetterLyricsKey] ?: true

    override suspend fun getLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<String> = BetterLyrics.getLyrics(title, artist, duration, album)

    override suspend fun getAllLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
        callback: (String) -> Unit,
    ) {
        BetterLyrics.getAllLyrics(title, artist, duration, album, callback)
    }
}
