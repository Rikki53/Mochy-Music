// the backup page's schedule, in the same grouped style as the rest of the page:
// back up on a schedule and how often, then how many backups the cloud keeps

package com.riki.chordwave.ui.screens.settings.integrations.backup

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.riki.chordwave.R
import com.riki.chordwave.backup.CloudBackupSchedule
import com.riki.chordwave.constants.CloudBackupAutoKey
import com.riki.chordwave.constants.CloudBackupEveryMinutesKey
import com.riki.chordwave.constants.CloudBackupKeepKey
import com.riki.chordwave.ui.component.AppSwitch
import com.riki.chordwave.ui.component.SettingsGroup
import com.riki.chordwave.ui.component.SettingsGroupStyle
import com.riki.chordwave.ui.component.SettingsItem
import com.riki.chordwave.ui.screens.settings.ValueTitle
import com.riki.chordwave.ui.screens.settings.storage.StepSlider
import com.riki.chordwave.ui.screens.settings.storage.StorageMuted
import com.riki.chordwave.ui.screens.settings.storage.storageText
import com.riki.chordwave.utils.rememberPreference

private const val MinutesInHour = 60
private const val MinutesInDay = 24 * MinutesInHour
private const val MinutesInWeek = 7 * MinutesInDay

@Composable
internal fun BackupScheduleCards(connected: Boolean) {
    val (auto, onAutoChange) = rememberPreference(CloudBackupAutoKey, defaultValue = false)
    val (everyMinutes, onEveryMinutesChange) = rememberPreference(CloudBackupEveryMinutesKey, CloudBackupSchedule.DefaultEveryMinutes)
    val (keep, onKeepChange) = rememberPreference(CloudBackupKeepKey, CloudBackupSchedule.DefaultKeep)
    val scheduled = auto && connected

    SettingsGroup(
        title = stringResource(R.string.backup_group_schedule),
        style = SettingsGroupStyle.Grouped,
        items = listOf(
            SettingsItem(
                title = { Text(stringResource(R.string.backup_auto_title)) },
                highlightKey = "Back up automatically",
                searchText = stringResource(R.string.backup_auto_title),
                descriptionText = stringResource(R.string.backup_auto_desc),
                icon = painterResource(R.drawable.update),
                iconShape = CircleShape,
                onClick = { if (connected) onAutoChange(!scheduled) },
                trailingContent = {
                    AppSwitch(checked = scheduled, onCheckedChange = onAutoChange, enabled = connected)
                },
            ),
            SettingsItem(
                title = { ValueTitle(stringResource(R.string.backup_every), everyLabel(everyMinutes)) },
                highlightKey = "How often",
                searchText = stringResource(R.string.backup_every),
                description = {
                    Column {
                        StepSlider(
                            steps = CloudBackupSchedule.EveryMinutesSteps,
                            value = everyMinutes,
                            onValueChange = onEveryMinutesChange,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        EndLabels(everyLabel(CloudBackupSchedule.EveryMinutesSteps.first()), everyLabel(CloudBackupSchedule.EveryMinutesSteps.last()))
                    }
                },
                icon = painterResource(R.drawable.timer),
                iconShape = CircleShape,
                isVisible = scheduled,
                isSubOption = true,
            ),
            SettingsItem(
                title = { ValueTitle(stringResource(R.string.backup_keep), pluralStringResource(R.plurals.backup_keep_count, keep, keep)) },
                highlightKey = "Keep in the cloud",
                searchText = stringResource(R.string.backup_keep),
                description = {
                    Column {
                        StepSlider(
                            steps = CloudBackupSchedule.KeepSteps,
                            value = keep,
                            onValueChange = onKeepChange,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        EndLabels(CloudBackupSchedule.KeepSteps.first().toString(), CloudBackupSchedule.KeepSteps.last().toString())
                        Text(
                            stringResource(R.string.backup_keep_note),
                            style = storageText(13f, FontWeight.Medium, StorageMuted, -0.2f),
                            modifier = Modifier.padding(top = 12.dp),
                        )
                    }
                },
                icon = painterResource(R.drawable.history),
                iconShape = CircleShape,
            ),
        ),
    )
}

@Composable
private fun EndLabels(start: String, end: String) {
    Row(Modifier.padding(top = 4.dp, start = 4.dp, end = 4.dp)) {
        Text(start, style = storageText(10f, FontWeight.Medium, StorageMuted, 0f), modifier = Modifier.weight(1f))
        Text(end, style = storageText(10f, FontWeight.Medium, StorageMuted, 0f))
    }
}

// the biggest whole unit the step fits, so 4320 minutes reads as every 3 days
@Composable
private fun everyLabel(minutes: Int): String = when {
    minutes % MinutesInWeek == 0 -> (minutes / MinutesInWeek).let { pluralStringResource(R.plurals.backup_every_weeks, it, it) }
    minutes % MinutesInDay == 0 -> (minutes / MinutesInDay).let { pluralStringResource(R.plurals.backup_every_days, it, it) }
    minutes % MinutesInHour == 0 -> (minutes / MinutesInHour).let { pluralStringResource(R.plurals.backup_every_hours, it, it) }
    else -> pluralStringResource(R.plurals.backup_every_minutes, minutes, minutes)
}
