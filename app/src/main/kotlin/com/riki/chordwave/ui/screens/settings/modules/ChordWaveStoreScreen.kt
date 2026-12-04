// settings -> modules -> modul store: chordwave's own catalog in mochy's module store dress (black page, grey cards, banner melting into the card, white get pill), downloaded with progress, hash-checked, then handed to the same installer every other module gets

package com.riki.chordwave.ui.screens.settings.modules

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import coil3.compose.AsyncImage
import com.riki.chordwave.R
import com.riki.chordwave.modules.ChordWaveStoreCatalog
import com.riki.chordwave.modules.StoreModule
import com.riki.chordwave.ui.component.ActionPromptDialog
import com.riki.chordwave.ui.component.LocalZoomOutOverlayState
import com.riki.chordwave.ui.theme.InterFontFamily
import com.riki.chordwave.ui.utils.stableStatusBars
import com.riki.chordwave.viewmodels.ModulesViewModel
import kotlinx.coroutines.launch
import java.util.Locale

const val ModulStoreRoute = "modul_store"

// the banner's foot turns into the card's grey over this short stretch, like the mochy store's cards
private val BannerCut = 30.dp
private val BannerCutBrush = Brush.verticalGradient(0f to Color.Transparent, 0.4f to BrowserCard.copy(alpha = 0.55f), 1f to BrowserCard)
private const val ListBannerRatio = 2f
// the same red as removing a module on its own page
private val RemoveFill = Color(0x33FF453A)
private val RemoveInk = Color(0xFFFF8A80)
private val InstalledPill = Color(0xFF5C5C5C)

private sealed interface StoreDownload {
    data object Idle : StoreDownload
    data class Running(val progress: Float) : StoreDownload
    data object Checking : StoreDownload
    data class Failed(val message: String) : StoreDownload
}

@Composable
fun ChordWaveStoreScreen(navController: NavController, viewModel: ModulesViewModel = hiltViewModel()) {
    val context = LocalContext.current
    val overlay = LocalZoomOutOverlayState.current
    val scope = rememberCoroutineScope()
    val entries by viewModel.entries.collectAsState()
    var catalog by remember { mutableStateOf<Result<List<StoreModule>>?>(null) }
    var reloadTick by remember { mutableStateOf(0) }
    val downloads = remember { mutableStateMapOf<String, StoreDownload>() }
    var removing by remember { mutableStateOf<StoreModule?>(null) }
    val statusTop = WindowInsets.stableStatusBars.asPaddingValues().calculateTopPadding()

    LaunchedEffect(reloadTick) { catalog = viewModel.storeCatalog() }

    fun download(module: StoreModule) {
        if (downloads[module.id] is StoreDownload.Running) return
        downloads[module.id] = StoreDownload.Running(0f)
        scope.launch {
            val file = viewModel.downloadStoreModule(module) { progress ->
                downloads[module.id] = StoreDownload.Running(progress)
            }.getOrElse { error ->
                downloads[module.id] = StoreDownload.Failed(
                    context.getString(
                        if (error is ChordWaveStoreCatalog.HashMismatchException) R.string.modul_store_hash_mismatch
                        else R.string.modul_store_download_failed
                    )
                )
                return@launch
            }
            downloads[module.id] = StoreDownload.Checking
            when (val checked = viewModel.checkZip(Uri.fromFile(file))) {
                is com.riki.chordwave.modules.ModuleRegistry.LinkCheck.Ready -> {
                    downloads[module.id] = StoreDownload.Idle
                    overlay.showAddCheckedSheet(checked, viewModel) { moduleId ->
                        viewModel.rememberStoreInstall(module.id, moduleId)
                        navController.navigate(moduleRoute(moduleId))
                    }
                }
                else -> downloads[module.id] = StoreDownload.Failed(
                    linkProblem(context, checked) ?: context.getString(R.string.modul_store_download_failed)
                )
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = StorePadding),
        ) {
            // room for the floating back button, like the mochy store's content top
            Spacer(Modifier.height(statusTop + 66.dp))
            BrowserSectionTitle(stringResource(R.string.modul_store_title))
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.modul_store_subtitle),
                color = BrowserSoft, fontFamily = InterFontFamily, fontSize = 14.sp, lineHeight = 20.sp,
            )
            Spacer(Modifier.height(22.dp))
            val result = catalog
            val modules = result?.getOrNull()
            when {
                result == null -> Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color.White)
                }
                modules == null -> {
                    Text(stringResource(R.string.modul_store_error), color = BrowserSoft, fontFamily = InterFontFamily, fontSize = 14.sp, lineHeight = 20.sp)
                    Spacer(Modifier.height(14.dp))
                    StorePill(text = stringResource(R.string.modul_store_retry), bright = true, fetching = false) { reloadTick++ }
                }
                modules.isEmpty() -> Text(
                    stringResource(R.string.modul_store_empty),
                    color = BrowserSoft, fontFamily = InterFontFamily, fontSize = 14.sp, lineHeight = 20.sp,
                )
                else -> modules.forEach { module ->
                    val installedId = viewModel.storeInstalledId(module.id)
                    StoreCard(
                        module = module,
                        installed = installedId != null,
                        download = downloads[module.id] ?: StoreDownload.Idle,
                        onDownload = { download(module) },
                        onRemove = { removing = module },
                    )
                    Spacer(Modifier.height(14.dp))
                }
            }
            Spacer(Modifier.height(140.dp))
        }
        BackButton(onClick = { navController.navigateUp() })
    }

    removing?.let { module ->
        ActionPromptDialog(
            title = stringResource(R.string.module_remove_title, module.title),
            onDismiss = { removing = null },
            onCancel = { removing = null },
            onConfirm = {
                viewModel.storeInstalledId(module.id)?.let { viewModel.remove(it) }
                viewModel.forgetStoreInstall(module.id)
                removing = null
            },
        ) {
            Text(stringResource(R.string.module_remove_body), fontFamily = InterFontFamily, fontSize = 14.sp, lineHeight = 20.sp)
        }
    }
}

/** one module in the list: its screenshot banner cut into the card's grey, then its icon, name, description, facts and the get pill */
@Composable
private fun StoreCard(
    module: StoreModule,
    installed: Boolean,
    download: StoreDownload,
    onDownload: () -> Unit,
    onRemove: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(CardRadius))
            .background(BrowserCard),
    ) {
        module.screenshotUrl?.let { shot ->
            Box(Modifier.fillMaxWidth().aspectRatio(ListBannerRatio)) {
                AsyncImage(model = shot, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(BannerCut).background(BannerCutBrush))
            }
        }
        Row(
            Modifier.padding(start = 13.dp, end = 18.dp, top = if (module.screenshotUrl != null) 4.dp else 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModuleLogo(module.id, module.title, size = 49, art = module.screenshotUrl, corner = 0.23f, fromStore = true)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(module.title, color = Color.White, fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = (-0.3).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (module.description.isNotBlank()) {
                    Text(module.description, color = BrowserSoft, fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                val facts = listOfNotNull(
                    module.version.takeIf { it.isNotBlank() }?.let { stringResource(R.string.modul_store_version, it) },
                    module.sizeBytes.takeIf { it > 0 }?.let { stringResource(R.string.modul_store_size, String.format(Locale.US, "%.1f", it / 1_000_000.0)) },
                )
                if (facts.isNotEmpty()) {
                    Text(facts.joinToString(" · "), color = BrowserSoft, fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(6.dp))
            when {
                installed -> Row(verticalAlignment = Alignment.CenterVertically) {
                    StorePill(text = stringResource(R.string.modul_store_installed), bright = false, fetching = false, onClick = null)
                    Spacer(Modifier.width(8.dp))
                    Box(
                        Modifier.size(42.dp).clip(CircleShape).background(RemoveFill).clickable(onClick = onRemove),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(R.drawable.delete), stringResource(R.string.modul_store_remove), tint = RemoveInk, modifier = Modifier.size(18.dp))
                    }
                }
                download is StoreDownload.Running || download is StoreDownload.Checking ->
                    StorePill(text = stringResource(R.string.modul_store_download), bright = true, fetching = true, onClick = null)
                else -> StorePill(text = stringResource(R.string.modul_store_download), bright = true, fetching = false, onClick = onDownload)
            }
        }
        when (download) {
            is StoreDownload.Running -> Column(Modifier.padding(start = 13.dp, end = 18.dp, bottom = 12.dp)) {
                LinearProgressIndicator(progress = { download.progress }, color = Color.White, trackColor = Color.White.copy(alpha = 0.2f), modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Text(stringResource(R.string.modul_store_downloading), color = BrowserSoft, fontFamily = InterFontFamily, fontSize = 12.sp)
            }
            is StoreDownload.Checking -> Text(
                stringResource(R.string.modul_store_checking),
                color = BrowserSoft, fontFamily = InterFontFamily, fontSize = 12.sp,
                modifier = Modifier.padding(start = 13.dp, end = 18.dp, bottom = 12.dp),
            )
            is StoreDownload.Failed -> Text(
                download.message,
                color = RemoveInk, fontFamily = InterFontFamily, fontSize = 12.sp, lineHeight = 16.sp,
                modifier = Modifier.padding(start = 13.dp, end = 18.dp, bottom = 12.dp),
            )
            StoreDownload.Idle -> Unit
        }
    }
}

/** the store's pill: white with black words for what it can do, grey once it's in, a spinner while it works */
@Composable
private fun StorePill(text: String, bright: Boolean, fetching: Boolean, onClick: (() -> Unit)?) {
    Box(
        modifier = Modifier
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (bright) Color.White else InstalledPill)
            .then(if (onClick != null) Modifier.clickable(enabled = !fetching, onClick = onClick) else Modifier)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (fetching) {
            CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
        } else {
            Text(text, color = if (bright) Color.Black else Color.White.copy(alpha = 0.8f), fontFamily = InterFontFamily, fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }
    }
}
