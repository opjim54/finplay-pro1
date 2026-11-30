package com.example.ui.screens.notes

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.AlarmOn
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Snooze
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.data.ai.NoteAiToolAction
import com.example.data.local.ItemReminderEntity
import com.example.data.local.TaskItemEntity
import com.example.domain.AlertPlaybackStream
import com.example.domain.DateTimeUtil
import com.example.domain.ReminderScheduler
import com.example.domain.TaskAlertSoundManager
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalStrings
import com.example.security.BiometricHelper
import com.example.ui.components.EmptyStateView
import com.example.ui.components.LedgerCard
import com.example.ui.theme.LocalFinanceColors
import kotlinx.coroutines.launch
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NoteAiToolsSheet(
    noteTitle: String,
    noteContent: String,
    onRunAiAction: suspend (NoteAiToolAction, String, String, String) -> Pair<String, String?>,
    onApplyContent: (String) -> Unit,
    onApplyTitle: (String) -> Unit,
    onApplyTags: (String) -> Unit,
    onExtractTasksToList: (List<String>) -> Unit,
    onAddChecklistLines: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val financeColors = LocalFinanceColors.current
    var selectedAction by remember { mutableStateOf(NoteAiToolAction.SUMMARIZE) }
    var extraInput by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var outputText by remember { mutableStateOf("") }
    var servedByBadge by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = financeColors.champagneGold)
                Text("AI Note Assistant (12 Tools)", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                NoteAiToolAction.entries.forEach { act ->
                    FilterChip(
                        selected = selectedAction == act,
                        onClick = { selectedAction = act },
                        label = { Text(act.title, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            Text(selectedAction.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (selectedAction == NoteAiToolAction.GENERATE_NOTE ||
                selectedAction == NoteAiToolAction.TRANSLATE ||
                selectedAction == NoteAiToolAction.ASK_YOUR_NOTES
            ) {
                OutlinedTextField(
                    value = extraInput,
                    onValueChange = { extraInput = it },
                    label = {
                        Text(
                            when (selectedAction) {
                                NoteAiToolAction.GENERATE_NOTE -> "Topic or outline prompt"
                                NoteAiToolAction.TRANSLATE -> "Target language (e.g., Bangla / English)"
                                else -> "Ask a question across your saved notes"
                            }
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Button(
                onClick = {
                    scope.launch {
                        busy = true
                        val (resText, badge) = onRunAiAction(selectedAction, noteTitle, noteContent, extraInput)
                        outputText = resText
                        servedByBadge = badge
                        busy = false
                    }
                },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth().testTag("run_note_ai_action_btn")
            ) {
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text("Run ${selectedAction.title}")
            }

            if (outputText.isNotBlank()) {
                LedgerCard(modifier = Modifier.fillMaxWidth()) {
                    servedByBadge?.let { b ->
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = b,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                    OutlinedTextField(
                        value = outputText,
                        onValueChange = { outputText = it },
                        minLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        when (selectedAction) {
                            NoteAiToolAction.GENERATE_TITLE -> Button(onClick = { onApplyTitle(outputText.trim()); onDismiss() }) {
                                Text("Use Title")
                            }
                            NoteAiToolAction.SMART_TAGS -> Button(onClick = { onApplyTags(outputText.trim()); onDismiss() }) {
                                Text("Apply Tags")
                            }
                            NoteAiToolAction.EXTRACT_TASKS -> Button(onClick = {
                                val lines = outputText.lines().map { it.trim().removePrefix("• ").removePrefix("- ") }.filter { it.isNotEmpty() }
                                onExtractTasksToList(lines)
                                onDismiss()
                            }) { Text("Create Good Tasks") }
                            NoteAiToolAction.GENERATE_CHECKLIST -> Button(onClick = {
                                val lines = outputText.lines().map { it.trim().removePrefix("• ").removePrefix("- ") }.filter { it.isNotEmpty() }
                                onAddChecklistLines(lines)
                                onDismiss()
                            }) { Text("Add to Checklist") }
                            else -> Button(onClick = { onApplyContent(outputText); onDismiss() }) {
                                Text("Apply to Note")
                            }
                        }
                        OutlinedButton(onClick = onDismiss) { Text("Close") }
                    }
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReminderPickerDialog(
    userId: Long,
    targetType: String,
    targetId: Long,
    itemTitle: String,
    baseDueAt: Long? = null,
    allowEditTitle: Boolean = false,
    onSaveReminder: (ItemReminderEntity) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isBn = LocalAppLanguage.current == AppLanguage.BANGLA
    val volumeDiag = remember { TaskAlertSoundManager.getVolumeDiagnostics(context) }
    val cal = remember {
        Calendar.getInstance().apply {
            timeInMillis = baseDueAt ?: (System.currentTimeMillis() + 15L * 60_000L)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }
    var customTitle by remember { mutableStateOf(itemTitle) }
    var pickedTimeMillis by remember { mutableLongStateOf(cal.timeInMillis) }
    var offsetMinutes by remember { mutableIntStateOf(0) }
    var repeatType by remember { mutableStateOf("NONE") }
    var customIntervalDays by remember { mutableStateOf("3") }

    val effectivePreviewAt = (pickedTimeMillis - offsetMinutes * 60_000L).coerceAtLeast(System.currentTimeMillis() + 5_000L)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.AlarmOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                    text = if (isBn) "নিখুঁত রিমাইন্ডার অ্যালার্ট" else "Exact Reminder Alert",
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (allowEditTitle) {
                    OutlinedTextField(
                        value = customTitle,
                        onValueChange = { customTitle = it },
                        label = { Text(if (isBn) "অ্যালার্টের নাম" else "Alert Title") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quick_reminder_title_input")
                    )
                } else {
                    Text(
                        itemTitle.ifBlank { targetType },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                Text(
                    text = if (isBn) "কুইক সময় বেছে নিন" else "Quick Exact Presets",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val quickPresets = listOf(
                        (if (isBn) "+১মি টেস্ট" else "+1m Test") to (System.currentTimeMillis() + 60_000L),
                        "+5m" to (System.currentTimeMillis() + 5L * 60_000L),
                        "+15m" to (System.currentTimeMillis() + 15L * 60_000L),
                        "+1h" to (System.currentTimeMillis() + 60L * 60_000L),
                        (if (isBn) "আজ রাত ৯টা" else "Tonight 9 PM") to Calendar.getInstance().apply {
                            set(Calendar.HOUR_OF_DAY, 21)
                            set(Calendar.MINUTE, 0)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                            if (timeInMillis <= System.currentTimeMillis() + 60_000L) add(Calendar.DAY_OF_YEAR, 1)
                        }.timeInMillis,
                        (if (isBn) "কাল সকাল ৮টা" else "Tomorrow 8 AM") to Calendar.getInstance().apply {
                            add(Calendar.DAY_OF_YEAR, 1)
                            set(Calendar.HOUR_OF_DAY, 8)
                            set(Calendar.MINUTE, 0)
                            set(Calendar.SECOND, 0)
                            set(Calendar.MILLISECOND, 0)
                        }.timeInMillis
                    )
                    quickPresets.forEach { (label, targetMs) ->
                        FilterChip(
                            selected = kotlin.math.abs(pickedTimeMillis - targetMs) < 30_000L,
                            onClick = {
                                pickedTimeMillis = targetMs
                                offsetMinutes = 0
                            },
                            label = { Text(label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val c = Calendar.getInstance().apply { timeInMillis = pickedTimeMillis }
                            DatePickerDialog(context, { _, y, m, d ->
                                c.set(y, m, d)
                                pickedTimeMillis = c.timeInMillis
                            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(DateTimeUtil.formatDate(pickedTimeMillis), maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = {
                            val c = Calendar.getInstance().apply { timeInMillis = pickedTimeMillis }
                            TimePickerDialog(context, { _, h, min ->
                                c.set(Calendar.HOUR_OF_DAY, h)
                                c.set(Calendar.MINUTE, min)
                                c.set(Calendar.SECOND, 0)
                                c.set(Calendar.MILLISECOND, 0)
                                pickedTimeMillis = c.timeInMillis
                            }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), false).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(DateTimeUtil.formatTime(pickedTimeMillis), maxLines = 1)
                    }
                }

                Text(
                    if (isBn) "আগে মনে করান" else "Notify Offset",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0 to "At time", 5 to "5m early", 15 to "15m early", 30 to "30m early", 60 to "1h early", 1440 to "1d early").forEach { (mins, lbl) ->
                        FilterChip(selected = offsetMinutes == mins, onClick = { offsetMinutes = mins }, label = { Text(lbl) })
                    }
                }

                Text(
                    if (isBn) "রিপিট নিয়ম" else "Repeat Rule",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("NONE", "DAILY", "WEEKLY", "MONTHLY", "YEARLY", "CUSTOM").forEach { rep ->
                        FilterChip(selected = repeatType == rep, onClick = { repeatType = rep }, label = { Text(rep) })
                    }
                }
                if (repeatType == "CUSTOM") {
                    OutlinedTextField(
                        value = customIntervalDays,
                        onValueChange = { customIntervalDays = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Repeat every (days)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = if (isBn) {
                                "নিখুঁত বাজবে: ${DateTimeUtil.formatDateTime(effectivePreviewAt)}"
                            } else {
                                "Rings exactly at ${DateTimeUtil.formatDateTime(effectivePreviewAt)}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        val streamLabel = if (volumeDiag.selectedStream == AlertPlaybackStream.MEDIA) "MEDIA" else "ALARM"
                        Text(
                            text = if (isBn) {
                                "লাউড $streamLabel সাউন্ড (${volumeDiag.effectivePercent}%) • নোটিফিকেশন মিউট থাকলেও শোনা যাবে"
                            } else {
                                "Loud $streamLabel audio (${volumeDiag.effectivePercent}%) • Plays even if Notification is muted"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val triggerAt = (pickedTimeMillis - offsetMinutes * 60_000L).coerceAtLeast(System.currentTimeMillis() + 5_000L)
                    val finalTitle = (if (allowEditTitle) customTitle else itemTitle).trim().ifBlank { "$targetType Alert" }
                    onSaveReminder(
                        ItemReminderEntity(
                            ownerUserId = userId,
                            targetType = targetType,
                            targetId = targetId,
                            titleSnapshot = finalTitle,
                            triggerAt = triggerAt,
                            offsetMinutes = offsetMinutes,
                            repeatType = repeatType,
                            repeatIntervalDays = (customIntervalDays.toIntOrNull() ?: 1).coerceAtLeast(1)
                        )
                    )
                    onDismiss()
                },
                modifier = Modifier.testTag("save_reminder_confirm_btn")
            ) { Text(if (isBn) "অ্যালার্ট সেভ করুন" else "Save Reminder") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (isBn) "বাতিল" else "Cancel") } }
    )
}

private fun formatRelativeCountdown(targetMs: Long, nowMs: Long, isBn: Boolean): String {
    val diffMs = targetMs - nowMs
    val absMins = (kotlin.math.abs(diffMs) / 60_000L).coerceAtLeast(0L)
    val days = absMins / 1440L
    val hours = (absMins % 1440L) / 60L
    val mins = absMins % 60L
    val body = when {
        days > 0L -> if (isBn) "${days}দি ${hours}ঘ" else "${days}d ${hours}h"
        hours > 0L -> if (isBn) "${hours}ঘ ${mins}মি" else "${hours}h ${mins}m"
        absMins == 0L -> if (isBn) "<১ মি" else "<1m"
        else -> if (isBn) "${mins}মি" else "${mins}m"
    }
    return if (diffMs >= 0L) {
        if (isBn) "$body বাকি" else "In $body"
    } else {
        if (isBn) "$body দেরি" else "Late $body"
    }
}

@Composable
private fun VolumeStreamBar(
    label: String,
    percent: Int,
    highlighted: Boolean,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
                color = if (highlighted) barColor else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            Text(
                text = "$percent%",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (highlighted) barColor else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        LinearProgressIndicator(
            progress = { (percent / 100f).coerceIn(0f, 1f) },
            color = barColor,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(50))
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemindersAndCalendarTab(
    reminders: List<ItemReminderEntity>,
    tasks: List<TaskItemEntity>,
    nowMillis: Long = System.currentTimeMillis(),
    alertSoundPath: String = "",
    alertSoundName: String = TaskAlertSoundManager.DEFAULT_SOUND_NAME,
    onPickCustomSound: () -> Unit = {},
    onPickPhoneRingtone: () -> Unit = {},
    onResetDefaultSound: () -> Unit = {},
    onSnoozeReminder: (Long, Int) -> Unit,
    onReschedule1Day: (Long) -> Unit,
    onDismissReminder: (Long) -> Unit,
    onDeleteReminder: (Long) -> Unit,
    onToggleTask: (TaskItemEntity) -> Unit,
    onOpenTask: (TaskItemEntity) -> Unit
) {
    val context = LocalContext.current
    val isBn = LocalAppLanguage.current == AppLanguage.BANGLA
    val now = nowMillis
    val financeColors = LocalFinanceColors.current
    var isPreviewPlaying by remember { mutableStateOf(false) }

    val volumeDiag = remember(now) { TaskAlertSoundManager.getVolumeDiagnostics(context) }
    val exactAlarmReady = remember(now) { ReminderScheduler.canScheduleExactAlarms(context) }
    val anyAudioActive = isPreviewPlaying || TaskAlertSoundManager.isPlaying()

    DisposableEffect(Unit) {
        onDispose {
            TaskAlertSoundManager.stopPlayback()
        }
    }

    val missedOrDue = remember(reminders, now) {
        reminders.filter { !it.isDismissed && (it.snoozedUntil ?: it.triggerAt) <= now }
    }
    val upcomingReminders = remember(reminders, now) {
        reminders.filter { !it.isDismissed && (it.snoozedUntil ?: it.triggerAt) > now }
    }
    val datedTasks = remember(tasks) {
        tasks.filter { !it.isCompleted && it.dueAt != null }.sortedBy { it.dueAt }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            val isCustomSound = alertSoundPath.isNotBlank()
            val activeStreamName = if (volumeDiag.selectedStream == AlertPlaybackStream.MEDIA) {
                if (isBn) "মিডিয়া ভলিউম" else "MEDIA Volume"
            } else {
                if (isBn) "অ্যালার্ম ভলিউম" else "ALARM Volume"
            }
            LedgerCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("task_alert_sound_card"),
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VolumeUp,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(10.dp).size(22.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isBn) "লাউড অ্যালার্ম ও মিডিয়া সাউন্ড ইঞ্জিন" else "Loud Alarm & Media Audio Engine",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = alertSoundName.ifBlank { TaskAlertSoundManager.DEFAULT_SOUND_NAME },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (isBn) {
                                "সক্রিয় চ্যানেল: $activeStreamName (${volumeDiag.effectivePercent}%) • নোটিফিকেশন মিউট থাকলেও জোরে বাজবে"
                            } else {
                                "Active channel: $activeStreamName (${volumeDiag.effectivePercent}%) • Loud even if Notification is muted"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    VolumeStreamBar(
                        label = if (isBn) "অ্যালার্ম" else "Alarm",
                        percent = volumeDiag.alarmPercent,
                        highlighted = volumeDiag.selectedStream == AlertPlaybackStream.ALARM,
                        barColor = Color(0xFF059669),
                        modifier = Modifier.weight(1f)
                    )
                    VolumeStreamBar(
                        label = if (isBn) "মিডিয়া" else "Media",
                        percent = volumeDiag.mediaPercent,
                        highlighted = volumeDiag.selectedStream == AlertPlaybackStream.MEDIA,
                        barColor = Color(0xFF2563EB),
                        modifier = Modifier.weight(1f)
                    )
                    VolumeStreamBar(
                        label = if (isBn) "নোটিফ." else "Notif",
                        percent = volumeDiag.notificationPercent,
                        highlighted = false,
                        barColor = MaterialTheme.colorScheme.outline,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Exact-Second Alarm Precision Indicator
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (exactAlarmReady) {
                        Color(0xFF059669).copy(alpha = 0.12f)
                    } else {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (exactAlarmReady) Color(0xFF059669).copy(alpha = 0.35f) else MaterialTheme.colorScheme.error.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("exact_alarm_status_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (exactAlarmReady) Icons.Default.AlarmOn else Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = if (exactAlarmReady) Color(0xFF059669) else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (exactAlarmReady) {
                                    if (isBn) "নিখুঁত সময়ে অ্যালার্ট সক্রিয় (Exact Alarm)" else "Exact-Second Alarm Active"
                                } else {
                                    if (isBn) "নিখুঁত অ্যালার্ম অনুমতি চালু করুন" else "Enable Exact Alarm Permission"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (exactAlarmReady) Color(0xFF047857) else MaterialTheme.colorScheme.error
                            )
                            Text(
                                text = if (exactAlarmReady) {
                                    if (isBn) "ডোজ মোড বা স্ক্রিন বন্ধ থাকলেও ঠিক সময়ে বাজবে" else "Fires on the exact second even when screen is off"
                                } else {
                                    if (isBn) "এক্সাক্ট অ্যালার্ম পারমিশন দিলে ১ সেকেন্ডও দেরি হবে না" else "Grant exact alarm access for zero-delay triggers"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (!exactAlarmReady) {
                            OutlinedButton(
                                onClick = {
                                    ReminderScheduler.buildExactAlarmSettingsIntent(context)?.let { intent ->
                                        runCatching { context.startActivity(intent) }
                                    }
                                },
                                modifier = Modifier.testTag("grant_exact_alarm_btn")
                            ) {
                                Icon(Icons.Default.Settings, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isBn) "চালু" else "Enable", maxLines = 1)
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = {
                            if (anyAudioActive) {
                                TaskAlertSoundManager.stopPlayback()
                                isPreviewPlaying = false
                            } else {
                                val started = TaskAlertSoundManager.playAlertSound(
                                    context = context,
                                    customPath = alertSoundPath,
                                    maxDurationMs = 15_000L,
                                    vibrate = true,
                                    onFinished = { isPreviewPlaying = false }
                                )
                                isPreviewPlaying = started
                            }
                        },
                        colors = if (anyAudioActive) {
                            ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                        } else {
                            ButtonDefaults.buttonColors()
                        },
                        modifier = Modifier.testTag("preview_task_alert_sound_btn")
                    ) {
                        Icon(
                            imageVector = if (anyAudioActive) Icons.Default.Stop else Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (anyAudioActive) {
                                if (isBn) "সাউন্ড থামান" else "Stop Sound"
                            } else {
                                if (isBn) "লাউড টেস্ট" else "Test Loud"
                            },
                            maxLines = 1
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            TaskAlertSoundManager.stopPlayback()
                            isPreviewPlaying = false
                            onPickCustomSound()
                        },
                        modifier = Modifier.testTag("pick_phone_alert_sound_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.AudioFile,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isBn) "ফোনের MP3 ফাইল" else "Phone MP3 Files",
                            maxLines = 1
                        )
                    }

                    OutlinedButton(
                        onClick = {
                            TaskAlertSoundManager.stopPlayback()
                            isPreviewPlaying = false
                            onPickPhoneRingtone()
                        },
                        modifier = Modifier.testTag("pick_phone_ringtone_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isBn) "রিংটোন" else "Ringtones",
                            maxLines = 1
                        )
                    }

                    if (isCustomSound) {
                        TextButton(
                            onClick = {
                                TaskAlertSoundManager.stopPlayback()
                                isPreviewPlaying = false
                                onResetDefaultSound()
                            },
                            modifier = Modifier.testTag("reset_default_alert_sound_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.RestartAlt,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isBn) "ডিফল্ট" else "Default", maxLines = 1)
                        }
                    }
                }
            }
        }

        if (missedOrDue.isNotEmpty()) {
            item {
                Text(
                    text = if (isBn) {
                        "মিসড ও চলমান অ্যালার্ট (${missedOrDue.size})"
                    } else {
                        "Missed & Overdue Reminders (${missedOrDue.size})"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
            }
            items(missedOrDue, key = { "missed_${it.id}" }) { rem ->
                val dueAt = rem.snoozedUntil ?: rem.triggerAt
                val relText = formatRelativeCountdown(dueAt, now, isBn)
                LedgerCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.NotificationsActive, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rem.titleSnapshot.ifBlank { rem.targetType }, fontWeight = FontWeight.Bold)
                            Text(
                                "${rem.targetType} • ${DateTimeUtil.formatDateTime(dueAt)} • $relText" +
                                    if (rem.escalationLevel > 0) " • L${rem.escalationLevel}" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OutlinedButton(onClick = {
                            TaskAlertSoundManager.stopPlayback()
                            onSnoozeReminder(rem.id, 10)
                        }) {
                            Icon(Icons.Default.Snooze, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("10m")
                        }
                        OutlinedButton(onClick = {
                            TaskAlertSoundManager.stopPlayback()
                            onSnoozeReminder(rem.id, 30)
                        }) { Text("30m") }
                        OutlinedButton(onClick = {
                            TaskAlertSoundManager.stopPlayback()
                            onReschedule1Day(rem.id)
                        }) { Text("+1 Day") }
                        Button(onClick = {
                            TaskAlertSoundManager.stopPlayback()
                            onDismissReminder(rem.id)
                        }) {
                            Icon(Icons.Default.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isBn) "সম্পন্ন" else "Done")
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = if (isBn) {
                    "আসন্ন নিখুঁত অ্যালার্ট (${upcomingReminders.size})"
                } else {
                    "Upcoming Exact Reminders (${upcomingReminders.size})"
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        if (upcomingReminders.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Default.Alarm,
                    title = if (isBn) "কোনো অ্যালার্ট সেট করা নেই" else "No Pending Reminders",
                    subtitle = if (isBn) {
                        "নিচের '+ নতুন অ্যালার্ট' বা যেকোনো নোট বা টাস্ক থেকে নিখুঁত সময়ের অ্যালার্ট যোগ করুন।"
                    } else {
                        "Tap '+ New Alert' below or attach reminders from any Note or Task."
                    }
                )
            }
        } else {
            items(upcomingReminders, key = { "up_${it.id}" }) { rem ->
                val targetAt = rem.snoozedUntil ?: rem.triggerAt
                val relText = formatRelativeCountdown(targetAt, now, isBn)
                LedgerCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Schedule, contentDescription = null, tint = financeColors.champagneGold)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    rem.titleSnapshot,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f, fill = false),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = relText,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                "${rem.targetType} • ${DateTimeUtil.formatDateTime(targetAt)} (${rem.repeatType})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onDeleteReminder(rem.id) }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete reminder", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (isBn) "টাস্ক ক্যালেন্ডার এজেন্ডা (${datedTasks.size})" else "Task Calendar Agenda (${datedTasks.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
        if (datedTasks.isEmpty()) {
            item {
                EmptyStateView(
                    icon = Icons.Default.CalendarMonth,
                    title = if (isBn) "কোনো নির্ধারিত টাস্ক নেই" else "No Scheduled Tasks",
                    subtitle = if (isBn) {
                        "যেকোনো টাস্কে তারিখ ও সময় যোগ করলে এখানে এজেন্ডা আকারে দেখাবে।"
                    } else {
                        "Set a Due Date & Time on any Task to see it in your Agenda."
                    }
                )
            }
        } else {
            items(datedTasks, key = { "agenda_${it.id}" }) { task ->
                val overdue = (task.dueAt ?: Long.MAX_VALUE) < now
                LedgerCard(
                    modifier = Modifier.fillMaxWidth().clickable { onOpenTask(task) }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(task.title, fontWeight = FontWeight.Bold)
                            Text(
                                "${task.categoryLabel} • ${DateTimeUtil.formatDateTime(task.dueAt!!)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (overdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                            )
                        }
                        OutlinedButton(onClick = { onToggleTask(task) }) { Text(if (isBn) "সম্পন্ন" else "Done") }
                    }
                }
            }
        }
        item { Spacer(modifier = Modifier.height(84.dp)) }
    }
}

@Composable
fun PrivateNoteUnlockDialog(
    pinEnabled: Boolean,
    biometricEnabled: Boolean,
    onVerifyPin: (String) -> Boolean,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit
) {
    val strings = LocalStrings.current
    val context = LocalContext.current
    var pinInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val activity = context as? FragmentActivity
    val bioAvailable = remember(activity) { activity != null && BiometricHelper.isBiometricAvailable(activity) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Unlock Private Note", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("This note is protected. Verify your App PIN or Biometric to view or edit.", style = MaterialTheme.typography.bodySmall)
                if (pinEnabled) {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = {
                            pinInput = it.filter { c -> c.isDigit() }.take(6)
                            errorMsg = null
                        },
                        label = { Text(strings.enterPinPrompt) },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    Text(
                        "Set an App PIN or Biometric lock in Settings for extra security, or tap Unlock below.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                errorMsg?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                if (bioAvailable && (biometricEnabled || !pinEnabled) && activity != null) {
                    OutlinedButton(
                        onClick = {
                            BiometricHelper.authenticate(
                                activity = activity,
                                title = "Unlock Private Note",
                                subtitle = "Authenticate to open locked note",
                                negativeText = strings.cancel,
                                onSuccess = onSuccess,
                                onError = { errorMsg = it }
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Fingerprint, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(strings.useBiometric)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                if (!pinEnabled) {
                    onSuccess()
                } else if (onVerifyPin(pinInput)) {
                    onSuccess()
                } else {
                    errorMsg = strings.wrongPinError
                }
            }) { Text("Unlock") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(strings.cancel) } }
    )
}
