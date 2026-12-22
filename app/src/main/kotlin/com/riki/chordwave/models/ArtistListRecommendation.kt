// ArtistListRecommendation.kt

package com.riki.chordwave.models

import com.riki.chordwave.module.catalog.CatalogItem

data class ArtistGroup(
    val artistName: String,
    val artistId: String?,
    val artistThumbnailUrl: String?,
    val items: List<CatalogItem>,
)
