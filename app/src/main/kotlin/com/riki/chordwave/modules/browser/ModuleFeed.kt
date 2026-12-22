// the module store's side of ChordWave's own module catalog: the modules in Rikki53/ChordWave-Modules, shown in the store and added by their release link

package com.riki.chordwave.modules.browser

import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import com.mochyy.mochymusic.module.ModuleFeature
import com.riki.chordwave.modules.CatalogModule
import com.riki.chordwave.modules.ModuleCatalog
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import com.riki.chordwave.ui.component.DiscordMarkdown
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** one module in mochy's bar; [id] is its forum post, which is how its zip is asked for */
data class FeedModule(
    val id: String,
    val name: String,
    val moduleId: String?,
    val version: String?,
    val author: String?,
    /** the maker's words with discord's formatting marks still in, for the store page to style */
    val description: String,
    /** the same words with the marks taken out, for a card's two lines and the search */
    val blurb: String,
    val kind: FeedKind,
    /** the post's tags in the forum, which are the store's categories */
    val tags: List<String>,
    val paid: Boolean,
    /** paid, and this person can't see its forum in discord yet */
    val locked: Boolean,
    val icon: String?,
    /** the store page's wide picture, set with /publish or /banner in discord */
    val banner: String?,
    /** the store page's screenshots, set with /preview */
    val previews: List<String>,
    val install: FeedInstall,
    /** a pack's modules, each added on its own; empty for anything else */
    val pack: List<PackItem>,
    /** the zip's size in bytes (a pack's zips together), null for a linked module */
    val size: Long?,
    /** when it last changed, in milliseconds */
    val updated: Long?,
    /** where a linked module is added from, or the page a web one opens */
    val link: String?,
    val postUrl: String,
    /** how many people added it from the store, counted once each */
    val downloads: Int = 0,
    /** the hub tile and the row inside it, as the feed read them from the manifest and the post's flairs */
    val category: String? = null,
    val subcategory: String? = null,
    /** a free zip's copy on mochy's cdn, fetched without asking the feed; null until the feed has copied it, and always for paid ones */
    val zipUrl: String? = null,
    /** what its maker said about ai art, shown as a note beside its flairs */
    val ai: FeedAi = FeedAi.None,
    /** this week's adds and last week's, for trending and its up or down arrow */
    val weekly: Int = 0,
    val lastWeek: Int = 0,
    /** how many people saved it, and whether this person did */
    val favourites: Int = 0,
    val favourite: Boolean = false,
)

/** the forum's ai tags, or the maker's answer on the publish form */
enum class FeedAi { None, Contains, Full }

/** "Fully AI Generated" and "Contains AI Assets" say how a module was made, so the store shows them as a note and not as flairs */
fun isAiTag(name: String): Boolean = AiTagPattern.containsMatchIn(name)

private val AiTagPattern = Regex("fully\\s*ai|contains\\s*ai", RegexOption.IGNORE_CASE)

/** how the store gets a module: its post's zip, a link added like a pasted one, a web page it opens, or a pack of several */
enum class FeedInstall { Zip, Link, Web, Pack }

/** one module in a pack: a zip in the pack's post, or a link it's added from like a pasted one */
data class PackItem(
    val id: String,
    val isLink: Boolean,
    val name: String,
    val moduleId: String?,
    val version: String?,
    val size: Long?,
    val icon: String?,
    val link: String?,
    /** this zip's copy on mochy's cdn, like [FeedModule.zipUrl] */
    val zipUrl: String? = null,
)

enum class FeedKind { Look, Player, Source, Other }

/** the store's charts, each a page of its own; [wire] is the feed's name for it */
enum class StoreChart(val wire: String) {
    TopPicks("top_picks"),
    Popular("popular"),
    MustHave("must_have"),
    HiRes("hi_res"),
    Minigames("minigame"),
    Trending("trending"),
    Favourited("favourited"),
    Newest("newest"),
    ;

    /** the mods' own lists, which the feed sends under collections */
    val isCollection: Boolean get() = this == MustHave || this == HiRes || this == Minigames

    companion object {
        fun fromWire(wire: String?): StoreChart? = entries.firstOrNull { it.wire == wire }
    }
}

/** who's signed in, for the chip at the top; [member] is whether they're in mochy's bar */
data class FeedPerson(val name: String, val avatar: String?, val member: Boolean, val invite: String?)

/** the same page with one module's heart changed, in every list it's in */
fun FeedResult.Modules.withFavourite(postId: String, on: Boolean, count: Int): FeedResult.Modules {
    fun List<FeedModule>.swap() = map { if (it.id == postId) it.copy(favourite = on, favourites = count) else it }
    return copy(
        modules = modules.swap(),
        chart = chart.swap(),
        popular = popular.swap(),
        collections = collections.mapValues { it.value.swap() },
        trending = trending.swap(),
        favourited = favourited.swap(),
        newest = newest.swap(),
        best = best.mapValues { it.value.swap() },
    )
}

/** how a pasted sign-in token went */
enum class RedeemResult { SignedIn, Wrong, TooMany, Offline, Unofficial }

sealed interface FeedResult {
    /** [chart] is best from community in order, [categories] the forum's tags the chips offer, [popular] the most added first, [collections] the mods' charts */
    data class Modules(
        val person: FeedPerson,
        val modules: List<FeedModule>,
        val chart: List<FeedModule>,
        val categories: List<String>,
        val popular: List<FeedModule> = emptyList(),
        val collections: Map<StoreChart, List<FeedModule>> = emptyMap(),
        /** this week's adds, most first */
        val trending: List<FeedModule> = emptyList(),
        /** the most saved first */
        val favourited: List<FeedModule> = emptyList(),
        /** changed in the last week, newest first */
        val newest: List<FeedModule> = emptyList(),
        /** the most added of a kind, for the store's best in rows */
        val best: Map<FeedKind, List<FeedModule>> = emptyMap(),
    ) : FeedResult
    data class NotMember(val person: FeedPerson?, val invite: String?) : FeedResult
    data object SignedOut : FeedResult
    /** the feed hasn't read the forums yet, a minute or so after it's first set up */
    data object WarmingUp : FeedResult
    data object Offline : FeedResult
    /** a fork or changed copy: the feed only answers official builds */
    data object Unofficial : FeedResult
    /** this build has no feed address yet */
    data object NotSetUp : FeedResult
}

@Singleton
class ModuleFeed @Inject constructor(
    @ApplicationContext private val context: Context,
    private val catalog: ModuleCatalog,
) {
    private val prefs = context.getSharedPreferences(PrefsName, Context.MODE_PRIVATE)

    // ChordWave's catalog needs no sign-in; the session stays empty so nothing waits on an account
    private val _session = MutableStateFlow<String?>(null)
    val session: StateFlow<String?> = _session.asStateFlow()

    val isSetUp: Boolean get() = FeedUrl.isNotBlank()

    /** no sign-in for ChordWave's catalog */
    fun signInUri(): Uri? = null

    fun finishSignIn(redirect: Uri): Boolean = false

    suspend fun redeemToken(token: String): RedeemResult = RedeemResult.Offline

    /** hearts are kept on this phone only; the new count, 1 when saved and 0 when not */
    suspend fun setFavourite(postId: String, on: Boolean): Int? = withContext(Dispatchers.IO) {
        val saved = prefs.getStringSet(FavouritesKey, emptySet()).orEmpty().toMutableSet()
        if (on) saved += postId else saved -= postId
        prefs.edit { putStringSet(FavouritesKey, saved) }
        lastModules = lastModules?.let { Cached(it.at, it.page.withFavourite(postId, on, if (on) 1 else 0)) }
        if (on) 1 else 0
    }

    suspend fun signOut() = Unit

    // the last catalog read and when, so opening the store again doesn't ask github again straight away
    private class Cached(val at: Long, val page: FeedResult.Modules)

    @Volatile private var lastModules: Cached? = null

    /** ChordWave's catalog as the store's list; one from the last minute is handed back as it is unless [fresh] */
    suspend fun load(fresh: Boolean = false): FeedResult {
        val last = lastModules
        if (!fresh && last != null && android.os.SystemClock.elapsedRealtime() - last.at < CacheMs) return last.page
        val result = fetch()
        if (result is FeedResult.Modules) {
            lastModules = Cached(android.os.SystemClock.elapsedRealtime(), result)
        } else if (last != null) {
            // offline with a list already read: keep showing it rather than an error
            return last.page
        }
        return result
    }

    /** nothing to report: the catalog is a plain file on github, it counts nobody */
    suspend fun reportAdded(postId: String) = Unit

    private suspend fun fetch(): FeedResult {
        val modules = catalog.load().getOrElse { return FeedResult.Offline }
        if (modules.isEmpty()) return FeedResult.Offline
        val favourites = prefs.getStringSet(FavouritesKey, emptySet()).orEmpty()
        val feedModules = modules.map { it.toFeedModule(favourites) }
        val best = listOf(FeedKind.Source, FeedKind.Look).associateWith { kind ->
            feedModules.filter { it.kind == kind }.take(BestMax)
        }
        return FeedResult.Modules(
            person = FeedPerson("", null, member = true, invite = null),
            modules = feedModules,
            chart = emptyList(),
            categories = feedModules.flatMap { it.tags }.distinct(),
            best = best,
            favourited = feedModules.filter { it.favourite },
        )
    }

    // a catalog entry as a store module: added by its github release link, like any module added by link
    private fun CatalogModule.toFeedModule(favourites: Set<String>): FeedModule {
        val id = url.trimEnd('/').substringAfterLast('/').ifBlank { name }
        val kind = when {
            ModuleFeature.AudioSource in adds || ModuleFeature.Catalog in adds -> FeedKind.Source
            ModuleFeature.Look in adds -> FeedKind.Look
            else -> FeedKind.Other
        }
        return FeedModule(
            id = id,
            name = name,
            moduleId = null,
            version = null,
            author = author,
            description = description,
            blurb = DiscordMarkdown.plain(description),
            kind = kind,
            tags = adds.map { it.tag() },
            paid = false,
            locked = false,
            icon = icon,
            banner = null,
            previews = emptyList(),
            install = FeedInstall.Link,
            pack = emptyList(),
            size = null,
            updated = null,
            link = url,
            postUrl = url,
            favourite = id in favourites,
            favourites = if (id in favourites) 1 else 0,
        )
    }

    private fun ModuleFeature.tag(): String = when (this) {
        ModuleFeature.AudioSource -> "source"
        ModuleFeature.Lyrics -> "lyrics"
        ModuleFeature.Look -> "look"
        ModuleFeature.Metadata -> "metadata"
        ModuleFeature.AudioProcessor -> "effects"
        ModuleFeature.Catalog -> "catalog"
        ModuleFeature.Cover -> "cover"
        ModuleFeature.Canvas -> "canvas"
        ModuleFeature.Integration -> "integration"
    }

    /** catalog modules come down by their release link, never through here */
    suspend fun download(postId: String, item: String? = null): File? = null

    companion object {
        // ChordWave's own module catalog; blank would hide the store card in settings
        const val FeedUrl = "https://raw.githubusercontent.com/Rikki53/ChordWave-Modules/main/catalog.json"

        private const val FavouritesKey = "favourites"
        private const val BestMax = 3
        private const val CacheMs = 60_000L
        private const val PrefsName = "module_browser"

        /** catalog pictures are plain links; nothing is served by a feed of ours */
        fun isOwnPicture(url: String?): Boolean = false
    }
}
