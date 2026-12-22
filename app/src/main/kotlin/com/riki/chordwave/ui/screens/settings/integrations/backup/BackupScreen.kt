// mochy → settings → integrations → backup: which cloud, back up now, the schedule, and bringing a backup back

package com.riki.chordwave.ui.screens.settings.integrations.backup

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.navigation.NavController
import com.riki.chordwave.BuildConfig
import com.riki.chordwave.R
import com.riki.chordwave.backup.BackupNames
import com.riki.chordwave.backup.CloudAccount
import com.riki.chordwave.backup.CloudBackupStep
import com.riki.chordwave.backup.CloudKind
import com.riki.chordwave.backup.CloudLogin
import com.riki.chordwave.backup.GoogleDriveSignIn
import com.riki.chordwave.ui.component.LocalZoomOutOverlayState
import com.riki.chordwave.ui.component.PopupSheetHandle
import com.riki.chordwave.ui.component.SettingsGroup
import com.riki.chordwave.ui.component.SettingsGroupStyle
import com.riki.chordwave.ui.component.SettingsItem
import com.riki.chordwave.ui.component.SubSettingsScaffold
import com.riki.chordwave.ui.screens.library.showConfirm
import com.riki.chordwave.ui.screens.settings.integrations.IntegrationPageSubtitle
import com.riki.chordwave.ui.screens.settings.storage.StorageDanger
import com.riki.chordwave.ui.screens.settings.storage.StorageMuted
import com.riki.chordwave.ui.screens.settings.storage.formatSize
import com.riki.chordwave.ui.screens.settings.storage.storageText
import com.riki.chordwave.ui.theme.CircleShape
import com.riki.chordwave.utils.FileLogTree
import com.riki.chordwave.viewmodels.BackupRestoreViewModel
import com.riki.chordwave.viewmodels.CloudBackupViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

const val BackupRoute = "integrations_settings/backup"

// onedrive stays off the page until its microsoft app is registered, the code behind it is ready
private val ShownClouds = listOf(CloudKind.Dropbox, CloudKind.WebDav)

@Composable
fun BackupScreen(
    navController: NavController,
    viewModel: CloudBackupViewModel = hiltViewModel(),
    localViewModel: BackupRestoreViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val overlay = LocalZoomOutOverlayState.current
    val account by viewModel.account.collectAsState()
    val login by viewModel.login.collectAsState()
    val step by viewModel.step.collectAsState()

    // local backup first: a file on this phone, no cloud account needed
    val localExportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch(Dispatchers.IO) { localViewModel.backup(context, uri) }
    }
    val localImportPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        overlay.showConfirm(
            title = context.getString(R.string.backup_local_restore_confirm_title),
            message = context.getString(R.string.backup_local_restore_confirm_message),
            action = context.getString(R.string.backup_local_restore_confirm_action),
        ) {
            scope.launch(Dispatchers.IO) { localViewModel.restore(context, uri) }
        }
    }
    fun localBackupFileName(): String {
        val device = BackupNames.thisDevice(Build.MODEL)
        val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
        return BackupNames.newName(device, stamp)
    }
    val driveAvailable = GoogleDriveSignIn.available(context)
    val signInToDrive = rememberGoogleDriveLogin(
        onAuthorized = viewModel::connectGoogleDrive,
        onProblem = { problem ->
            Toast.makeText(context, viewModel.messageOf(problem), Toast.LENGTH_LONG).show()
        },
    )

    LaunchedEffect(login) {
        (login as? CloudLogin.Failed)?.let {
            Toast.makeText(context, viewModel.messageOf(it.problem), Toast.LENGTH_LONG).show()
            viewModel.dismissLoginProblem()
        }
    }
    LaunchedEffect(step) {
        when (val now = step) {
            CloudBackupStep.BackedUp -> {
                Toast.makeText(context, context.getString(R.string.backup_done_toast, account?.kind?.label.orEmpty()), Toast.LENGTH_SHORT).show()
                viewModel.acknowledge()
            }
            is CloudBackupStep.Failed -> {
                Toast.makeText(context, now.message, Toast.LENGTH_LONG).show()
                viewModel.acknowledge()
            }
            else -> Unit
        }
    }
    // back from the browser without an answer, give the redirect a moment to land before the rows go back to sign in
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch {
            delay(1_500)
            viewModel.cancelWaiting()
        }
    }

    fun openWebDav() {
        var sheet: PopupSheetHandle? = null
        sheet = overlay.showWithHandle {
            WebDavSignInContent(
                viewModel = viewModel,
                current = account?.takeIf { it.kind == CloudKind.WebDav },
                onConnected = { host ->
                    sheet?.dismiss()
                    Toast.makeText(context, context.getString(R.string.backup_connected_toast, host), Toast.LENGTH_LONG).show()
                },
            )
        }
    }

    fun signIn(kind: CloudKind) {
        if (kind == CloudKind.GoogleDrive) {
            signInToDrive()
            return
        }
        if (kind == CloudKind.WebDav) {
            openWebDav()
            return
        }
        scope.launch {
            val uri = viewModel.loginUri(kind)
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: ActivityNotFoundException) {
                viewModel.cancelWaiting()
                Toast.makeText(context, context.getString(R.string.backup_no_browser), Toast.LENGTH_LONG).show()
            }
        }
    }

    fun openRestore() {
        viewModel.loadBackups()
        overlay.show { RestoreBackupContent(viewModel) }
    }

    // dev builds only: share the log file, so a backup that fails can be read without a computer attached
    fun exportLog() {
        val file = FileLogTree.logFile(context)
        if (!file.exists() || file.length() == 0L) {
            Toast.makeText(context, context.getString(R.string.backup_no_log), Toast.LENGTH_SHORT).show()
            return
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.FileProvider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(send, context.getString(R.string.backup_share_log)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    SubSettingsScaffold(
        title = stringResource(R.string.integration_backup_name),
        onBack = { navController.navigateUp() },
        backLabel = stringResource(R.string.integrations),
    ) {
        IntegrationPageSubtitle(stringResource(R.string.backup_page_subtitle))
        LocalBackupGroup(
            onBackUp = { localExportPicker.launch(localBackupFileName()) },
            onRestore = { localImportPicker.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
        )
        Spacer(Modifier.height(16.dp))
        CloudGroup(
            account = account,
            login = login,
            showDrive = driveAvailable || account?.kind == CloudKind.GoogleDrive,
            isConfigured = { kind ->
                if (kind == CloudKind.GoogleDrive) driveAvailable else viewModel.isConfigured(kind)
            },
            onSignIn = ::signIn,
            onDisconnect = viewModel::disconnect,
        )
        Spacer(Modifier.height(16.dp))
        BackupsGroup(account = account, step = step, onBackUp = viewModel::backUpNow, onRestore = ::openRestore)
        account?.lastProblem?.takeIf { step == CloudBackupStep.Idle }?.let { problem ->
            Text(
                stringResource(R.string.backup_last_failed, viewModel.messageOf(problem)),
                style = storageText(13f, FontWeight.Medium, StorageDanger, -0.2f),
                modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        BackupScheduleCards(connected = account != null)
        if (BuildConfig.DEBUG) {
            Spacer(Modifier.height(16.dp))
            DeveloperBackupGroup(onExportLog = ::exportLog)
        }
        Spacer(Modifier.height(140.dp))
    }
}

/** a row per cloud, the connected one ticked, and a way to disconnect */
@Composable
private fun CloudGroup(
    account: CloudAccount?,
    login: CloudLogin,
    showDrive: Boolean,
    isConfigured: (CloudKind) -> Boolean,
    onSignIn: (CloudKind) -> Unit,
    onDisconnect: () -> Unit,
) {
    val providers = if (showDrive) ShownClouds + CloudKind.GoogleDrive else ShownClouds
    val clouds = providers.map { kind ->
        val connected = account?.kind == kind
        val configured = isConfigured(kind)
        SettingsItem(
            title = { Text(kind.label) },
            highlightKey = kind.label,
            searchText = kind.label,
            descriptionText = when {
                login is CloudLogin.InBrowser && login.kind == kind -> stringResource(R.string.backup_waiting_browser)
                login is CloudLogin.Finishing && login.kind == kind -> stringResource(R.string.backup_finishing_sign_in)
                connected && kind == CloudKind.WebDav -> stringResource(R.string.backup_webdav_connected, account?.name.orEmpty())
                connected -> stringResource(R.string.backup_signed_in_as, account?.name.orEmpty())
                !configured -> stringResource(R.string.backup_not_set_up)
                else -> null
            },
            icon = painterResource(if (kind == CloudKind.WebDav) R.drawable.storage else R.drawable.cloud),
            iconShape = CircleShape,
            enabled = configured,
            // tapping the connected one signs in again, to switch accounts or fix a login that stopped working
            onClick = { onSignIn(kind) },
            trailingContent = if (connected) {
                { Icon(painterResource(R.drawable.check), contentDescription = null) }
            } else {
                null
            },
        )
    }
    val disconnect = account?.let {
        SettingsItem(
            title = { Text(stringResource(R.string.backup_disconnect)) },
            icon = painterResource(R.drawable.logout),
            iconShape = CircleShape,
            onClick = onDisconnect,
        )
    }
    SettingsGroup(
        title = stringResource(R.string.backup_group_where),
        style = SettingsGroupStyle.Grouped,
        items = clouds + listOfNotNull(disconnect),
    )
    // dropbox's app is still in development mode, so new sign-ins can stop; someone already connected keeps working
    if (account?.kind != CloudKind.Dropbox && isConfigured(CloudKind.Dropbox)) {
        Text(
            stringResource(R.string.backup_dropbox_notice),
            style = storageText(13f, FontWeight.Medium, StorageMuted, -0.2f),
            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 8.dp),
        )
    }
}

/** back up now, with how the last one went or how far this one is, and restore */
@Composable
private fun BackupsGroup(
    account: CloudAccount?,
    step: CloudBackupStep,
    onBackUp: () -> Unit,
    onRestore: () -> Unit,
) {
    val resting = step == CloudBackupStep.Idle
    val status = stepText(step) ?: when {
        account == null -> stringResource(R.string.backup_connect_first)
        account.lastBackupAt > 0 -> stringResource(
            R.string.backup_last,
            DateUtils.getRelativeTimeSpanString(account.lastBackupAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
            formatSize(account.lastBackupBytes),
        )
        else -> stringResource(R.string.backup_never)
    }
    SettingsGroup(
        title = stringResource(R.string.backup_group_backups),
        style = SettingsGroupStyle.Grouped,
        items = listOf(
            SettingsItem(
                title = { Text(stringResource(R.string.backup_now)) },
                highlightKey = "Back up now",
                descriptionText = status,
                icon = painterResource(R.drawable.backup),
                iconShape = CircleShape,
                enabled = account != null && resting,
                onClick = onBackUp,
            ),
            SettingsItem(
                title = { Text(stringResource(R.string.backup_restore_title)) },
                highlightKey = "Restore a backup",
                icon = painterResource(R.drawable.restore),
                iconShape = CircleShape,
                enabled = account != null && resting,
                onClick = onRestore,
            ),
        ),
    )
}

/** how far a backup or restore has got, or null while nothing is running */
@Composable
internal fun stepText(step: CloudBackupStep): String? = when (step) {
    is CloudBackupStep.Packing -> stringResource(R.string.backup_packing, percent(step.progress))
    is CloudBackupStep.Uploading -> stringResource(R.string.backup_uploading, percent(step.progress))
    is CloudBackupStep.Downloading -> stringResource(R.string.backup_downloading, percent(step.progress))
    is CloudBackupStep.Unpacking -> stringResource(R.string.backup_unpacking, percent(step.progress))
    CloudBackupStep.Restored -> stringResource(R.string.backup_restored)
    else -> null
}

private fun percent(progress: Float): Int = (progress * 100).toInt().coerceIn(0, 100)

/** local backup first: a file on this phone, no cloud account needed */
@Composable
private fun LocalBackupGroup(
    onBackUp: () -> Unit,
    onRestore: () -> Unit,
) {
    SettingsGroup(
        title = stringResource(R.string.backup_group_local),
        style = SettingsGroupStyle.Grouped,
        items = listOf(
            SettingsItem(
                title = { Text(stringResource(R.string.backup_local_now)) },
                highlightKey = "Back up now local",
                descriptionText = stringResource(R.string.backup_local_now_desc),
                icon = painterResource(R.drawable.storage),
                iconShape = CircleShape,
                onClick = onBackUp,
            ),
            SettingsItem(
                title = { Text(stringResource(R.string.backup_local_restore_title)) },
                highlightKey = "Restore from file",
                descriptionText = stringResource(R.string.backup_local_restore_desc),
                icon = painterResource(R.drawable.restore),
                iconShape = CircleShape,
                onClick = onRestore,
            ),
        ),
    )
}

/** dev builds only: the log file is only written in debug builds, so this row lives on its own instead of mixed in with the backup actions */
@Composable
private fun DeveloperBackupGroup(
    onExportLog: () -> Unit,
) {
    SettingsGroup(
        title = stringResource(R.string.backup_group_developer),
        style = SettingsGroupStyle.Grouped,
        items = listOf(
            SettingsItem(
                title = { Text(stringResource(R.string.backup_export_log)) },
                highlightKey = "Export log",
                descriptionText = stringResource(R.string.backup_export_log_desc),
                icon = painterResource(R.drawable.share),
                iconShape = CircleShape,
                onClick = onExportLog,
            ),
        ),
    )
}
