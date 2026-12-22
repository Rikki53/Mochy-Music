// PillReadings.kt

package com.riki.chordwave.floating

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import com.riki.chordwave.constants.LyricsRomanizeAsMainKey
import com.riki.chordwave.constants.TranslateLanguageKey
import com.riki.chordwave.constants.TranslateModeKey
import com.riki.chordwave.constants.TranslateSourceLanguageKey
import com.riki.chordwave.db.entities.LyricsEntity
import com.riki.chordwave.lyrics.GoogleTranslateEngine
import com.riki.chordwave.lyrics.LyricsEntry
import com.riki.chordwave.lyrics.LyricsTranslationHelper
import com.riki.chordwave.lyrics.YouTubeCaptionTranslation
import com.riki.chordwave.ui.player.LineReading
import com.riki.chordwave.ui.player.RomanizeLanguageKeys
import com.riki.chordwave.ui.player.readSong
import com.riki.chordwave.utils.dataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

// the reading and translation settings the lyrics page uses, read straight from the store since the pill has no screen of its own
internal data class ReadingSettings(
    val romanize: Map<Preferences.Key<Boolean>, Boolean>,
    val romanizedAsMain: Boolean,
    val language: String,
    val sourceLanguage: String,
    val mode: String,
    val hangul: Boolean,
)

internal fun readingSettings(context: Context): Flow<ReadingSettings> = context.dataStore.data
    .map { prefs ->
        ReadingSettings(
            romanize = RomanizeLanguageKeys.associateWith { prefs[it] ?: com.riki.chordwave.constants.defaultRomanize(it) },
            romanizedAsMain = prefs[LyricsRomanizeAsMainKey] ?: false,
            language = prefs[TranslateLanguageKey]?.takeIf { it.isNotBlank() } ?: com.riki.chordwave.constants.defaultTranslateLanguage(),
            sourceLanguage = prefs[TranslateSourceLanguageKey]?.takeIf { it.isNotBlank() } ?: "auto",
            mode = prefs[TranslateModeKey] ?: "line",
            hangul = (prefs[com.riki.chordwave.constants.LyricsReadingScriptKey] ?: com.riki.chordwave.constants.defaultReadingScript()) == "hangul",
        )
    }
    .distinctUntilChanged()

// every line's romanisation, worked out the way the lyrics page does it; null when the song is in nothing mochy romanises
internal suspend fun romanizedLines(lines: List<LyricsEntry>, settings: ReadingSettings): List<LineReading?>? {
    val out = arrayOfNulls<LineReading>(lines.size)
    readSong(lines, allowed = { settings.romanize[it] != false }, hangul = settings.hangul) { index, reading -> out[index] = reading }
    return out.takeIf { found -> found.any { !it?.text.isNullOrBlank() } }?.toList()
}

// the translation the lyrics page would show: the saved one when it's in the chosen language, otherwise google's, kept in memory so it never replaces one the page saved
internal suspend fun translatedLines(lines: List<LyricsEntry>, saved: LyricsEntity?, settings: ReadingSettings): List<String?>? {
    val sung = lines.withIndex().filter { it.value.text.isNotBlank() }
    if (sung.isEmpty()) return null
    val target = settings.language
    val tags = setOf(
        target,
        LyricsTranslationHelper.languageTag(settings.sourceLanguage, target),
        YouTubeCaptionTranslation.storedLanguageTag(target),
    )
    val stored = saved?.takeIf { it.translatedLyrics.isNotBlank() && it.translationMode == settings.mode && it.translationLanguage in tags }
    val texts = stored?.translatedLyrics?.lines()
        ?: GoogleTranslateEngine.translate(sung.map { it.value.text }, target, settings.sourceLanguage)
        ?: return null
    val out = arrayOfNulls<String>(lines.size)
    sung.forEachIndexed { k, (index, entry) ->
        // a line already in the target language comes back the same, and showing it twice only doubles it
        out[index] = texts.getOrNull(k)?.takeIf { it.isNotBlank() && !it.trim().equals(entry.text.trim(), ignoreCase = true) }
    }
    return out.toList().takeIf { found -> found.any { it != null } }
}
