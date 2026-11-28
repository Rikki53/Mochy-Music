// SimilarRecommendation.kt

package com.riki.chordwave.models

import com.music.innertube.models.YTItem
import com.riki.chordwave.db.entities.LocalItem

data class SimilarRecommendation(
    val title: LocalItem,
    val items: List<YTItem>,
)
