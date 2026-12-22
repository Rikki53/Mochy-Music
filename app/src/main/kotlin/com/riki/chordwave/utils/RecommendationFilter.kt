// RecommendationFilter.kt

package com.riki.chordwave.utils

import androidx.media3.common.MediaItem
import com.riki.chordwave.db.entities.Album
import com.riki.chordwave.db.entities.Artist
import com.riki.chordwave.db.entities.LocalItem
import com.riki.chordwave.db.entities.Song
import com.mochyy.mochymusic.module.catalog.CatalogItem
import com.mochyy.mochymusic.module.catalog.SongItem
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

// what home, radio and autoplay leave out whatever else is set: songs you said not to recommend, and anything by an artist you blocked
object RecommendationFilter {
    val changes: Flow<Unit> = combine(NotRecommended.changes, BlockedArtists.changes) { _, _ -> }

    val isEmpty: Boolean get() = NotRecommended.songs.isEmpty() && BlockedArtists.isEmpty

    fun unwanted(item: CatalogItem): Boolean = (item is SongItem && item.id in NotRecommended) || BlockedArtists.blocks(item)

    fun unwanted(song: Song): Boolean = song.id in NotRecommended || BlockedArtists.blocks(song)

    fun unwanted(item: LocalItem): Boolean = when (item) {
        is Song -> unwanted(item)
        is Album -> item.artists.any { BlockedArtists.blocks(it.id, it.name) }
        is Artist -> BlockedArtists.blocks(item.artist.id, item.artist.name)
        else -> false
    }

    fun unwanted(item: MediaItem): Boolean = item.mediaId in NotRecommended || BlockedArtists.blocks(item)
}
