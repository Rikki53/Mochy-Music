// NetEaseLyricsProvider.kt

package com.riki.chordwave.lyrics

import android.content.Context
import com.music.directlyrics.NetEase
import com.riki.chordwave.constants.EnableNetEaseKey
import com.riki.chordwave.utils.dataStore
import com.riki.chordwave.utils.get

object NetEaseLyricsProvider : LyricsProvider {
    override val name = "NetEase"
    override fun isEnabled(context: Context): Boolean = context.dataStore[EnableNetEaseKey] ?: true

    override suspend fun getLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<String> = NetEase.getLyrics(title, artist, duration)
}
