// QQMusicLyricsProvider.kt

package com.riki.chordwave.lyrics

import android.content.Context
import com.music.directlyrics.QQMusic
import com.riki.chordwave.constants.EnableQQMusicKey
import com.riki.chordwave.utils.dataStore
import com.riki.chordwave.utils.get

object QQMusicLyricsProvider : LyricsProvider {
    override val name = "QQMusic"
    override fun isEnabled(context: Context): Boolean = context.dataStore[EnableQQMusicKey] ?: true

    override suspend fun getLyrics(
        id: String,
        title: String,
        artist: String,
        duration: Int,
        album: String?,
    ): Result<String> = QQMusic.getLyrics(title, artist, duration)
}
