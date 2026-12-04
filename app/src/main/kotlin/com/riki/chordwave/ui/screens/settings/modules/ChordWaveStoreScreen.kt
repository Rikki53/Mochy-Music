// settings → modules → modul store: chordwave's own catalog, downloaded with progress, hash-checked, then handed to the same installer every other module gets

package com.riki.chordwave.ui.screens.settings.modules

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.riki.chordwave.ui.component.SheetPillButton
import com.riki.chordwave.ui.component.SubSettingsScaffold
import com.riki.chordwave.ui.screens.audiolab.LabColors
import com.riki.chordwave.ui.screens.search.SearchColors
import com.riki.chordwave.viewmodels.ModulesViewModel
import kotlinx.coroutines.launch
import java.util.Locale

const val ModulStoreRoute = "modul_store"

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

    SubSettingsScaffold(
        title = stringResource(R.string.modul_store_title),
        onBack = { navController.navigateUp() },
    ) {
        Text(
            stringResource(R.string.modul_store_subtitle),
            color = SearchColors.Secondary, fontSize = 14.sp, lineHeight = 20.sp,
        )
        Spacer(Modifier.height(20.dp))
        val result = catalog
        val modules = result?.getOrNull()
        when {
            result == null -> Box(Modifier.fillMaxWidth().padding(vertical = 32.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = SearchColors.Primary)
            }
            modules == null -> {
                Text(stringResource(R.string.modul_store_error), color = SearchColors.Secondary, fontSize = 14.sp, lineHeight = 20.sp)
                Spacer(Modifier.height(14.dp))
                SheetPillButton(text = stringResource(R.string.modul_store_retry), onClick = { reloadTick++ })
            }
            modules.isEmpty() -> Text(
                stringResource(R.string.modul_store_empty),
                color = SearchColors.Secondary, fontSize = 14.sp, lineHeight = 20.sp,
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
        Spacer(Modifier.height(120.dp))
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
            Text(stringResource(R.string.module_remove_body), fontSize = 14.sp, lineHeight = 20.sp)
        }
    }
}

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
            .clip(RoundedCornerShape(26.dp))
            .background(LabColors.Card)
            .padding(bottom = 16.dp),
    ) {
        module.screenshotUrl?.let { shot ->
            AsyncImage(
                model = shot,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(170.dp),
            )
        }
        Column(Modifier.padding(horizontal = 18.dp)) {
            Spacer(Modifier.height(14.dp))
            Text(module.title, color = LabColors.Primary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            if (module.description.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(module.description, color = LabColors.Secondary, fontSize = 13.5.sp, lineHeight = 19.sp)
            }
            Spacer(Modifier.height(8.dp))
            val facts = listOfNotNull(
                module.version.takeIf { it.isNotBlank() }?.let { stringResource(R.string.modul_store_version, it) },
                module.sizeBytes.takeIf { it > 0 }?.let { stringResource(R.string.modul_store_size, String.format(Locale.US, "%.1f", it / 1_000_000.0)) },
            )
            if (facts.isNotEmpty()) {
                Text(facts.joinToString(" · "), color = LabColors.Secondary, fontSize = 12.5.sp)
                Spacer(Modifier.height(12.dp))
            }
            when {
                installed -> Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.modul_store_installed), color = LabColors.Primary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(14.dp))
                    SheetPillButton(text = stringResource(R.string.modul_store_remove), onClick = onRemove)
                }
                download is StoreDownload.Running -> Column {
                    LinearProgressIndicator(progress = { download.progress }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(R.string.modul_store_downloading), color = LabColors.Secondary, fontSize = 13.sp)
                }
                download is StoreDownload.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = SearchColors.Primary, modifier = Modifier.width(20.dp).height(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(stringResource(R.string.modul_store_checking), color = LabColors.Secondary, fontSize = 13.sp)
                }
                else -> SheetPillButton(text = stringResource(R.string.modul_store_download), onClick = onDownload)
            }
            (download as? StoreDownload.Failed)?.let { ProblemText(it.message) }
        }
    }
}
