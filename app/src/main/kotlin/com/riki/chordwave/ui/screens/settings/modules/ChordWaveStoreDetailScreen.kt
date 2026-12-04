// a store module's own page, dressed like mochy's module store page: its banner melting into a page tinted from it, its icon, name and get button, its size, kind and date, what its maker wrote, and its previews

package com.riki.chordwave.ui.screens.settings.modules

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import com.riki.chordwave.LocalPlayerAwareWindowInsets
import com.riki.chordwave.R
import com.riki.chordwave.modules.StoreModule
import com.riki.chordwave.ui.component.ActionPromptDialog
import com.riki.chordwave.ui.component.ScrollAwayCover
import com.riki.chordwave.ui.component.containerTransformTarget
import com.riki.chordwave.ui.component.coverTintBackground
import com.riki.chordwave.ui.theme.InterFontFamily
import com.riki.chordwave.ui.utils.isWideLayout
import com.riki.chordwave.viewmodels.ModulesViewModel

/** the list hands its module over in the back stack, so the page opens on it at once; after a process death it reads the catalog again by [id] */
@Composable
fun ChordWaveStoreDetailScreen(navController: NavController, id: String, viewModel: ModulesViewModel = hiltViewModel()) {
    val entries by viewModel.entries.collectAsState()
    val handed = remember(id) {
        navController.previousBackStackEntry?.savedStateHandle?.get<StoreModule>(StoreModuleHandKey)?.takeIf { it.id == id }
    }
    var module by remember(id) { mutableStateOf(handed) }
    var gone by remember(id) { mutableStateOf(false) }
    val downloads = rememberStoreDownloads(viewModel, navController)
    val added = remember(entries) { addedModules(entries) }
    val bottom = LocalPlayerAwareWindowInsets.current.asPaddingValues().calculateBottomPadding()
    val wide = isWideLayout()
    val scroll = rememberScrollState()
    val bannerPx = with(LocalDensity.current) { StoreBannerHeight.toPx() }
    var removing by remember { mutableStateOf(false) }

    LaunchedEffect(id) {
        if (module == null) {
            module = viewModel.storeCatalog().getOrNull()?.firstOrNull { it.id == id }
            if (module == null) gone = true
        }
    }

    val current = module
    val feed = remember(current, entries) { current?.asFeedModule(viewModel.storeInstalledId(current.id)) }
    val art = remember(feed?.banner, feed?.icon) { listOfNotNull(feed?.banner ?: feed?.icon) }

    Box(
        Modifier
            .fillMaxSize()
            // grows out of the card that was tapped, like a playlist out of its cover
            .containerTransformTarget(moduleTransitionKey(id), sourceCornerRadius = CardRadius)
            .background(Color.Black)
            .coverTintBackground(art, seed = id),
    ) {
        // on a tablet or a phone on its side the words stay in a readable column under the full-width banner
        val column = Modifier.widthIn(max = StorePageMaxWidth).fillMaxWidth().padding(horizontal = 24.dp)
        Column(Modifier.fillMaxSize().verticalScroll(scroll), horizontalAlignment = Alignment.CenterHorizontally) {
            // like home's hero: as the page scrolls the banner zooms, blurs and dissolves, read at draw time so it never recomposes
            ScrollAwayCover(
                progress = { (scroll.value / bannerPx).coerceIn(0f, 1f) },
                follow = 0.2f,
                modifier = Modifier.fillMaxWidth().height(StoreBannerHeight),
            ) {
                StoreBannerArt(feed?.banner ?: feed?.icon)
            }
            if (current == null || feed == null) {
                if (gone) {
                    Text(stringResource(R.string.module_store_gone), color = Color.White.copy(alpha = 0.62f), fontFamily = InterFontFamily, fontSize = 15.sp, modifier = column)
                }
                return@Column
            }
            val action = actionFor(feed, added)
            val entry = entries.firstOrNull { it.id == viewModel.storeInstalledId(current.id) }
            Column(column.pullUp(HeaderOverlap)) {
                StoreHeader(feed, action, downloads.fetching(current.id), onAction = { downloads.start(current) }, onRemove = { removing = true })
                val state = downloads.states[current.id] ?: StoreDownload.Idle
                if (state != StoreDownload.Idle) {
                    Spacer(Modifier.height(14.dp))
                    StoreDownloadProgress(state)
                }
                Spacer(Modifier.height(22.dp))
                StoreFacts(feed)
                if (action == BrowserAction.Update) {
                    Spacer(Modifier.height(22.dp))
                    UpdateNotice(feed, installed = entry?.module?.info?.version, fetching = downloads.fetching(current.id)) { downloads.start(current) }
                }
                Spacer(Modifier.height(if (action == BrowserAction.Update) 14.dp else 26.dp))
                AboutCard(feed)
            }
            if (removing && entry != null) {
                ActionPromptDialog(
                    title = stringResource(R.string.module_remove_title, current.title),
                    onDismiss = { removing = false },
                    onCancel = { removing = false },
                    onConfirm = {
                        viewModel.remove(entry.id)
                        viewModel.forgetStoreInstall(current.id)
                        removing = false
                    },
                ) {
                    Text(stringResource(R.string.module_remove_body), fontFamily = InterFontFamily, fontSize = 14.sp, lineHeight = 20.sp)
                }
            }
            if (feed.previews.isNotEmpty()) {
                Spacer(Modifier.height(24.dp))
                StorePreviews(feed, column, wide)
            }
            Spacer(Modifier.height(bottom + 40.dp))
        }
        BackButton(onClick = { navController.navigateUp() })
    }
}
