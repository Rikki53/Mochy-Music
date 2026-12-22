// SimilarRecommendation.kt

package com.riki.chordwave.models

import com.mochyy.mochymusic.module.catalog.CatalogItem
import com.riki.chordwave.db.entities.LocalItem

data class SimilarRecommendation(
    val title: LocalItem,
    val items: List<CatalogItem>,
)
