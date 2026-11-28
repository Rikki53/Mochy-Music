// DeezerLyricsProvider.kt

package com.riki.chordwave.lyrics

import android.content.Context
import com.music.directlyrics.Deezer
import com.riki.chordwave.constants.EnableDeezerKey
import com.riki.chordwave.utils.dataStore
import com.riki.chordwave.utils.get

object DeezerLyricsProvider : LyricsProvider {
    override val name = "Deezer"
    override fun isEnabled(context: Context): Boolean = context.dataStore[EnableDeezerKey] ?: true

    override suspend fun getLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<String> = Deezer.getLyrics(title, artist, duration)
}
