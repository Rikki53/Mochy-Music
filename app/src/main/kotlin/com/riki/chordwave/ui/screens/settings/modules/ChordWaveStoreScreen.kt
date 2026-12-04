// settings -> modules -> modul store: chordwave's own catalog dressed exactly like mochy's module store (top picks under the focused pick's glow, the updates row, categories with their sticky chips and search, and a card per module), with the catalog read live from the admin page's file instead of mochy's feed

package com.riki.chordwave.ui.screens.settings.modules

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.riki.chordwave.R
import com.riki.chordwave.modules.ChordWaveStoreCatalog
import com.riki.chordwave.modules.ModuleRegistry.LinkCheck
import com.riki.chordwave.modules.StoreModule
import com.riki.chordwave.modules.browser.FeedInstall
import com.riki.chordwave.modules.browser.FeedKind
import com.riki.chordwave.modules.browser.FeedModule
import com.riki.chordwave.ui.component.GlassState
import com.riki.chordwave.ui.component.LocalZoomOutOverlayState
import com.riki.chordwave.ui.component.PopupSheetState
import com.riki.chordwave.ui.component.glassRoot
import com.riki.chordwave.ui.theme.InterFontFamily
import com.riki.chordwave.ui.utils.stableStatusBars
import com.riki.chordwave.viewmodels.ModulesViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

const val ModulStoreRoute = "modul_store"
const val ModulStoreDetailRoutePattern = "modul_store/{id}"
fun modulStoreDetailRoute(id: String) = "modul_store/${Uri.encode(id)}"

// where the list hands its module to the detail page, so opening one never waits on the catalog again.
// in memory only: saved state can't hold a StoreModule (it isn't parcelable) and throws on the tap,
// so after a process death the page reads the catalog again by id instead
internal object StoreModuleHand {
    var module: StoreModule? = null
}

// on a tablet the store stays this wide in the middle, so cards don't stretch edge to edge
private val StoreMaxWidth = 1100.dp
// the next top pick peeks in from the right so it's clear there's more to swipe to
private val FeaturedPeek = 72.dp
private val FeaturedGap = 17.dp
private val FeaturedMaxWidth = 420.dp
// the catalog has no chart of its own; its newest modules stand in as the top picks
private const val TopPicksCount = 10

private val StoreDatePatterns = listOf(
    "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
    "yyyy-MM-dd'T'HH:mm:ssXXX",
    "yyyy-MM-dd'T'HH:mm:ss.SSS",
    "yyyy-MM-dd'T'HH:mm:ss",
    "yyyy-MM-dd HH:mm:ss",
    "yyyy-MM-dd",
)

private fun storeDateMillis(raw: String): Long? {
    val text = raw.trim().takeIf { it.isNotEmpty() } ?: return null
    for (pattern in StoreDatePatterns) {
        val parsed = runCatching {
            SimpleDateFormat(pattern, Locale.ROOT).apply { isLenient = false }.parse(text)?.time
        }.getOrNull()
        if (parsed != null) return parsed
    }
    return null
}

/**
 * one catalog entry in the shape mochy's store pieces draw. the catalog carries no maker of its own, so the
 * maker line stays out; its icon picture stands as the module's icon while it lists one, else the first
 * screenshot does, and its category becomes the module's one tag (the store's chips and the page's flairs).
 * [installedEntryId] is the installed module this entry became, so the store's own added/update logic finds it.
 */
internal fun StoreModule.asFeedModule(installedEntryId: String?): FeedModule = FeedModule(
    id = id,
    name = title,
    moduleId = installedEntryId,
    version = version.takeIf { it.isNotBlank() },
    author = null,
    description = description,
    blurb = description,
    kind = FeedKind.Other,
    tags = listOfNotNull(category.takeIf { it.isNotBlank() }),
    paid = false,
    locked = false,
    icon = iconUrl ?: screenshotUrl,
    banner = screenshotUrl,
    // the previews row keys its pictures by url, so the same shot twice would clash
    previews = screenshotUrls.distinct(),
    install = FeedInstall.Zip,
    pack = emptyList(),
    size = sizeBytes.takeIf { it > 0 },
    updated = storeDateMillis(updatedAt) ?: storeDateMillis(uploadedAt),
    link = null,
    postUrl = "",
)

internal sealed interface StoreDownload {
    data object Idle : StoreDownload
    data class Running(val progress: Float) : StoreDownload
    data object Checking : StoreDownload
    data class Failed(val message: String) : StoreDownload
}

/** downloads with progress and the hash check, then the same checked sheet every other module gets; one per store page, shared by its cards */
internal class StoreDownloadState(
    private val viewModel: ModulesViewModel,
    private val navController: NavController,
    private val overlay: PopupSheetState,
    private val context: Context,
    private val scope: CoroutineScope,
) {
    val states = mutableStateMapOf<String, StoreDownload>()

    fun fetching(id: String): Boolean = states[id] is StoreDownload.Running || states[id] is StoreDownload.Checking

    fun start(module: StoreModule) {
        if (states[module.id] is StoreDownload.Running) return
        states[module.id] = StoreDownload.Running(0f)
        scope.launch {
            val file = viewModel.downloadStoreModule(module) { progress ->
                states[module.id] = StoreDownload.Running(progress)
            }.getOrElse { error ->
                states[module.id] = StoreDownload.Failed(
                    context.getString(
                        if (error is ChordWaveStoreCatalog.HashMismatchException) R.string.modul_store_hash_mismatch
                        else R.string.modul_store_download_failed
                    )
                )
                return@launch
            }
            states[module.id] = StoreDownload.Checking
            when (val checked = viewModel.checkZip(Uri.fromFile(file))) {
                is LinkCheck.Ready -> {
                    states[module.id] = StoreDownload.Idle
                    overlay.showAddCheckedSheet(checked, viewModel) { moduleId ->
                        viewModel.rememberStoreInstall(module.id, moduleId)
                        navController.navigate(moduleRoute(moduleId))
                    }
                }
                else -> states[module.id] = StoreDownload.Failed(
                    linkProblem(context, checked) ?: context.getString(R.string.modul_store_download_failed)
                )
            }
        }
    }
}

@Composable
internal fun rememberStoreDownloads(viewModel: ModulesViewModel, navController: NavController): StoreDownloadState {
    val context = LocalContext.current
    val overlay = LocalZoomOutOverlayState.current
    val scope = rememberCoroutineScope()
    return remember(viewModel, navController, overlay, context, scope) {
        StoreDownloadState(viewModel, navController, overlay, context, scope)
    }
}

/** the download's progress under a card or a page header: a bar while it comes down, a line while it's checked, the reason when it fails */
@Composable
internal fun StoreDownloadProgress(state: StoreDownload, modifier: Modifier = Modifier) {
    when (state) {
        is StoreDownload.Running -> Column(modifier) {
            LinearProgressIndicator(progress = { state.progress }, color = Color.White, trackColor = Color.White.copy(alpha = 0.2f), modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.modul_store_downloading), color = BrowserSoft, fontFamily = InterFontFamily, fontSize = 12.sp)
        }
        StoreDownload.Checking -> Text(
            stringResource(R.string.modul_store_checking),
            color = BrowserSoft, fontFamily = InterFontFamily, fontSize = 12.sp, modifier = modifier,
        )
        is StoreDownload.Failed -> Text(
            state.message,
            color = Color(0xFFFF8A80), fontFamily = InterFontFamily, fontSize = 12.sp, lineHeight = 16.sp, modifier = modifier,
        )
        StoreDownload.Idle -> Unit
    }
}

// a null category is every module there is; a picked one keeps only its own shelf, and the search reads name, words and shelf
private fun List<FeedModule>.matchingStore(query: String, category: String?): List<FeedModule> {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
    return filter { module ->
        val fits = category == null || category in module.tags
        val text = "${module.name} ${module.blurb} ${module.tags.joinToString(" ")}".lowercase()
        fits && words.all { it in text }
    }
}

@Composable
fun ChordWaveStoreScreen(navController: NavController, viewModel: ModulesViewModel = hiltViewModel()) {
    val entries by viewModel.entries.collectAsState()
    var catalog by remember { mutableStateOf<Result<List<StoreModule>>?>(null) }
    var reloadTick by remember { mutableStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var searching by rememberSaveable { mutableStateOf(false) }
    val downloads = rememberStoreDownloads(viewModel, navController)
    val list = rememberLazyListState()
    val picks = rememberLazyListState()
    val glass = remember { GlassState() }
    val statusTop = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()
    val pageWidth = min(LocalConfiguration.current.screenWidthDp.dp, StoreMaxWidth)
    val columns = when {
        pageWidth >= 900.dp -> 3
        pageWidth >= 600.dp -> 2
        else -> 1
    }
    val modules = catalog?.getOrNull()
    val added = remember(entries) { addedModules(entries) }
    val feed = remember(modules, entries) { modules.orEmpty().map { it.asFeedModule(viewModel.storeInstalledId(it.id)) } }
    val byId = remember(modules) { modules.orEmpty().associateBy { it.id } }
    val topPicks = remember(feed) { feed.sortedByDescending { it.updated ?: Long.MIN_VALUE }.take(TopPicksCount) }
    // the shelves the catalog actually uses, in the order they first appear; none while no module carries one
    val categories = remember(feed) { feed.flatMap { it.tags }.distinct() }
    // a shelf picked before a reload can be gone from the new catalog; it falls back to all rather than an empty page
    val activeCategory = category?.takeIf { it in categories }
    val filtered = remember(feed, query, activeCategory) { feed.matchingStore(query, activeCategory) }
    val rows = remember(filtered, columns) { filtered.chunked(columns) }
    val pending = remember(feed, entries, added) { pendingUpdates(feed, entries, added).filter { it.post != null } }
    val featuredWidth = min(pageWidth - StorePadding - FeaturedPeek, FeaturedMaxWidth)
    val halfPick = with(LocalDensity.current) { ((featuredWidth + FeaturedGap) / 2).toPx() }
    val focused by remember(picks, halfPick) {
        derivedStateOf { picks.firstVisibleItemIndex + if (picks.firstVisibleItemScrollOffset > halfPick) 1 else 0 }
    }
    val glow = topPicks.getOrNull(focused)?.let { it.banner ?: it.icon }
    // the chips' slot follows the top picks' title and row, the updates row, and the categories title
    val chipsIndex = (if (topPicks.isEmpty()) 0 else 2) + (if (pending.isEmpty()) 0 else 1) + 1
    val stick = rememberStick(list, chipsIndex, statusTop)
    val veil = rememberVeil(list)
    val searchShown = animateFloatAsState(if (searching) 1f else 0f, tween(300, easing = FastOutSlowInEasing), label = "search")
    val closeSearch = {
        query = ""
        searching = false
    }
    BackHandler(enabled = searching) { closeSearch() }

    LaunchedEffect(reloadTick) { catalog = viewModel.storeCatalog() }

    // coming back to the page (or the app) re-reads the catalog, so modules and shelves uploaded
    // from the admin page while the store sat open show up without leaving and re-entering
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        if (catalog != null) reloadTick++
    }

    val open = remember(navController) {
        { module: StoreModule ->
            StoreModuleHand.module = module
            navController.navigate(modulStoreDetailRoute(module.id))
        }
    }
    val openFeed: (FeedModule) -> Unit = remember(open, byId) { { feedModule: FeedModule -> byId[feedModule.id]?.let(open) } }
    val act: (FeedModule) -> Unit = remember(downloads, byId) { { feedModule: FeedModule -> byId[feedModule.id]?.let { downloads.start(it) } } }
    val fetchingId = downloads.states.entries.firstOrNull { it.value is StoreDownload.Running || it.value is StoreDownload.Checking }?.key

    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.TopCenter) {
        if (modules != null) TopPicksGlow(glow, list)
        Box(Modifier.fillMaxSize().widthIn(max = StoreMaxWidth)) {
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize().glassRoot(glass, isActive = { veil.value > 0f }),
                contentPadding = PaddingValues(top = storeContentTop(statusTop), bottom = 140.dp),
            ) {
                when {
                    catalog == null -> items(3, key = { "bone$it" }, contentType = { "bone" }) {
                        BrowserBoneCard(Modifier.padding(horizontal = StorePadding, vertical = 7.dp))
                    }
                    modules == null -> item(key = "note", contentType = "note") {
                        BrowserNote(
                            title = null,
                            body = stringResource(R.string.modul_store_error),
                            modifier = Modifier.padding(horizontal = StorePadding),
                            primary = stringResource(R.string.modul_store_retry),
                            onPrimary = { reloadTick++ },
                        )
                    }
                    modules.isEmpty() -> item(key = "note", contentType = "note") {
                        BrowserNote(null, stringResource(R.string.modul_store_empty), Modifier.padding(horizontal = StorePadding))
                    }
                    else -> {
                        if (topPicks.isNotEmpty()) {
                            item(key = "best-title", contentType = "title") {
                                BrowserSectionTitle(stringResource(R.string.module_store_best), Modifier.padding(start = StorePadding, end = StorePadding, bottom = 16.dp))
                            }
                            item(key = "best", contentType = "best") {
                                TopPicks(topPicks, picks, featuredWidth, added, fetchingId, openFeed, act)
                            }
                        }
                        if (pending.isNotEmpty()) {
                            item(key = "updates", contentType = "updates") {
                                UpdatesRow(
                                    pending,
                                    onClick = { pending.firstOrNull()?.post?.let(openFeed) },
                                    modifier = Modifier.padding(start = StorePadding, end = StorePadding, bottom = 26.dp),
                                )
                            }
                        }
                        item(key = CategoriesKey, contentType = "title") {
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(StoreTitleHeight)
                                    .padding(horizontal = StorePadding)
                                    .graphicsLayer { alpha = 1f - searchShown.value * (1f - stick.value) },
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                BrowserSectionTitle(stringResource(R.string.module_store_categories), Modifier.padding(end = StoreButton + 12.dp))
                            }
                        }
                        // the chips themselves float over this gap, so they can stick under the bar once it reaches it
                        item(key = ChipsKey, contentType = "chips") { Spacer(Modifier.height(StoreChipsHeight + 18.dp)) }
                        if (rows.isEmpty()) {
                            item(key = "nothing", contentType = "note") {
                                BrowserNote(null, stringResource(R.string.module_browser_nothing), Modifier.padding(horizontal = StorePadding))
                            }
                        }
                        items(rows, key = { "row-${it.first().id}" }, contentType = { "row" }) { row ->
                            Row(Modifier.padding(horizontal = StorePadding, vertical = 7.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                row.forEach { module ->
                                    Column(Modifier.weight(1f)) {
                                        BrowserModuleCard(module, actionFor(module, added), fetchingId == module.id, openFeed, act, Modifier.fillMaxWidth())
                                        val state = downloads.states[module.id] ?: StoreDownload.Idle
                                        if (state != StoreDownload.Idle) {
                                            Spacer(Modifier.height(8.dp))
                                            StoreDownloadProgress(state, Modifier.padding(horizontal = 4.dp))
                                        }
                                    }
                                }
                                repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
            StoreChrome(
                statusTop = statusTop,
                person = null,
                glass = glass,
                list = list,
                chipsIndex = chipsIndex,
                veil = veil,
                stick = stick,
                searchShown = searchShown,
                showStore = modules != null,
                categories = categories,
                category = activeCategory,
                onCategory = { category = it },
                searching = searching,
                query = query,
                onQuery = { query = it },
                onSearch = { searching = true },
                onCloseSearch = closeSearch,
                onBack = { navController.navigateUp() },
            )
        }
    }
}
