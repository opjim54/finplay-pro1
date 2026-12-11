package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AlarmOn
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TaskAlt
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ai.NoteAiToolAction
import com.example.data.local.ItemReminderEntity
import com.example.data.local.KeepNoteEntity
import com.example.data.local.NoteVersionEntity
import com.example.data.local.TaskItemEntity
import com.example.data.local.TaskListEntity
import com.example.domain.AlertPlaybackStream
import com.example.domain.DateTimeUtil
import com.example.domain.ReminderScheduler
import com.example.domain.TaskAlertSoundManager
import com.example.i18n.AppLanguage
import com.example.i18n.LocalAppLanguage
import com.example.i18n.LocalStrings
import com.example.ui.screens.notes.NoteEditorSheet
import com.example.ui.screens.notes.NotesStudioTab
import com.example.ui.screens.notes.PrivateNoteUnlockDialog
import com.example.ui.screens.notes.ReminderPickerDialog
import com.example.ui.screens.notes.RemindersAndCalendarTab
import com.example.ui.screens.notes.TaskDetailsSheet
import com.example.ui.screens.notes.TasksProTab
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow

@Composable
fun NotesAndTasksScreen(
    userId: Long,
    activeNotes: List<KeepNoteEntity>,
    archivedNotes: List<KeepNoteEntity>,
    trashedNotes: List<KeepNoteEntity>,
    tasks: List<TaskItemEntity>,
    taskLists: List<TaskListEntity>,
    reminders: List<ItemReminderEntity>,
    pinEnabled: Boolean,
    biometricEnabled: Boolean,
    taskAlertSoundPath: String = "",
    taskAlertSoundName: String = TaskAlertSoundManager.DEFAULT_SOUND_NAME,
    onPickCustomAlertSound: (Uri) -> Unit = {},
    onResetAlertSoundToDefault: () -> Unit = {},
    onEvaluateDueReminders: () -> Unit = {},
    onVerifyPin: (String) -> Boolean,
    observeNoteVersions: (Long) -> Flow<List<NoteVersionEntity>>,
    onRunNoteAiAction: suspend (NoteAiToolAction, String, String, String) -> Pair<String, String?>,
    onCreateTasksFromAi: (List<String>, Long, String) -> Unit,
    onSaveNote: (KeepNoteEntity, Boolean, List<ItemReminderEntity>) -> Unit,
    onRestoreNoteVersion: (Long, NoteVersionEntity) -> Unit,
    onBulkUpdateNotes: (List<KeepNoteEntity>) -> Unit,
    onDeleteNoteForever: (Long) -> Unit,
    onSaveTaskList: (TaskListEntity) -> Unit,
    onDeleteTaskList: (Long) -> Unit,
    onSaveTask: (TaskItemEntity, List<ItemReminderEntity>) -> Unit,
    onToggleTaskCompleted: (TaskItemEntity) -> Unit,
    onReorderTasks: (List<TaskItemEntity>) -> Unit,
    onDeleteTask: (Long) -> Unit,
    onSaveReminder: (ItemReminderEntity) -> Unit,
    onSnoozeReminder: (Long, Int) -> Unit,
    onRescheduleReminder1Day: (Long) -> Unit,
    onDismissReminder: (Long) -> Unit,
    onDeleteReminder: (Long) -> Unit
) {
    val context = LocalContext.current
    val strings = LocalStrings.current
    val isBn = LocalAppLanguage.current == AppLanguage.BANGLA
    var selectedSection by remember { mutableIntStateOf(0) } // 0 = Notes Studio, 1 = Tasks Pro, 2 = Alerts & Agenda
    var searchQuery by remember { mutableStateOf("") }
    var selectedTaskListId by remember { mutableStateOf<Long?>(null) }

    var editingNote by remember { mutableStateOf<KeepNoteEntity?>(null) }
    var showNoteEditor by remember { mutableStateOf(false) }
    var pendingLockedNote by remember { mutableStateOf<KeepNoteEntity?>(null) }

    var editingTask by remember { mutableStateOf<TaskItemEntity?>(null) }
    var showTaskEditor by remember { mutableStateOf(false) }
    var showQuickAlertDialog by remember { mutableStateOf(false) }

    val customAlertAudioLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data
            if (uri != null) {
                onPickCustomAlertSound(uri)
            }
        }
    }

    val ringtonePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI, Uri::class.java)
            } else {
                result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            }
            if (uri != null) {
                onPickCustomAlertSound(uri)
            }
        }
    }

    if (selectedSection != 0) {
        BackHandler { selectedSection = 0 }
    }

    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(reminders) {
        now = System.currentTimeMillis()
        onEvaluateDueReminders()
        while (true) {
            delay(5_000L)
            now = System.currentTimeMillis()
            onEvaluateDueReminders()
        }
    }

    val missedReminderCount = remember(reminders, now) {
        reminders.count { !it.isDismissed && (it.snoozedUntil ?: it.triggerAt) <= now }
    }
    val nextUpcomingReminder = remember(reminders, now) {
        reminders
            .filter { !it.isDismissed && (it.snoozedUntil ?: it.triggerAt) > now }
            .minByOrNull { it.snoozedUntil ?: it.triggerAt }
    }
    val completedTaskCount = remember(tasks) { tasks.count { it.isCompleted } }
    val pendingTaskCount = remember(tasks) { tasks.count { !it.isCompleted } }
    val completionRatio by animateFloatAsState(
        targetValue = if (tasks.isEmpty()) 0f else completedTaskCount.toFloat() / tasks.size.toFloat(),
        animationSpec = tween(350),
        label = "notes_tasks_completion"
    )
    val volumeDiag = remember(now, selectedSection) { TaskAlertSoundManager.getVolumeDiagnostics(context) }
    val exactAlarmReady = remember(now, selectedSection) { ReminderScheduler.canScheduleExactAlarms(context) }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(10.dp))

            // Premium Workspace Command Header Card
            Surface(
                shape = RoundedCornerShape(22.dp),
                border = BorderStroke(1.dp, Color(0xFFD4AF37).copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    Color(0xFF07221B),
                                    Color(0xFF0B3B2E),
                                    Color(0xFF102A43)
                                )
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 13.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.notesAndTasks,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isBn) {
                                    "স্মার্ট নোটস • টাস্ক ও নিখুঁত সময়ে লাউড অ্যালার্ট"
                                } else {
                                    "Smart Notes • Tasks & Exact-Time Loud Alerts"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFA7F3D0),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, Color(0xFFFDE68A).copy(alpha = 0.45f)),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { selectedSection = 2 }
                                .testTag("open_alert_sound_settings_btn")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.VolumeUp,
                                    contentDescription = if (isBn) "অ্যালার্ট সাউন্ড" else "Alert Sound",
                                    tint = Color(0xFFFDE68A),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (volumeDiag.selectedStream == AlertPlaybackStream.MEDIA) "MEDIA" else "ALARM",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = Color(0xFFFDE68A)
                                )
                            }
                        }
                    }

                    // 3 Live Productivity Telemetry Pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HeroMetricTile(
                            label = if (isBn) "নোটস" else "Notes",
                            value = "${activeNotes.size}",
                            sub = "${activeNotes.count { it.isPinned }} ${if (isBn) "পিন" else "pinned"}",
                            accent = Color(0xFF38BDF8),
                            onClick = { selectedSection = 0 },
                            modifier = Modifier.weight(1f)
                        )
                        HeroMetricTile(
                            label = if (isBn) "টাস্ক" else "Tasks",
                            value = "$completedTaskCount/${tasks.size}",
                            sub = if (pendingTaskCount == 0 && tasks.isNotEmpty()) {
                                if (isBn) "সব সম্পন্ন!" else "All done!"
                            } else {
                                "$pendingTaskCount ${if (isBn) "বাকি" else "left"}"
                            },
                            accent = Color(0xFF34D399),
                            onClick = { selectedSection = 1 },
                            modifier = Modifier.weight(1f)
                        )
                        HeroMetricTile(
                            label = if (isBn) "পরবর্তী অ্যালার্ট" else "Next Alert",
                            value = when {
                                missedReminderCount > 0 -> "$missedReminderCount!"
                                nextUpcomingReminder != null -> DateTimeUtil.formatTime(
                                    nextUpcomingReminder.snoozedUntil ?: nextUpcomingReminder.triggerAt
                                )
                                else -> if (isBn) "ফাঁকা" else "None"
                            },
                            sub = when {
                                missedReminderCount > 0 -> if (isBn) "মিসড অ্যালার্ট" else "Missed alert"
                                exactAlarmReady -> if (isBn) "নিখুঁত অ্যালার্ম চালু" else "Exact active"
                                else -> if (isBn) "অনুমতি দিন" else "Tap to enable"
                            },
                            accent = if (missedReminderCount > 0) Color(0xFFF87171) else Color(0xFFFBBF24),
                            onClick = { selectedSection = 2 },
                            modifier = Modifier.weight(1.15f)
                        )
                    }

                    if (tasks.isNotEmpty()) {
                        LinearProgressIndicator(
                            progress = { completionRatio },
                            color = Color(0xFF34D399),
                            trackColor = Color.White.copy(alpha = 0.14f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(50))
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = selectedSection == 0,
                    onClick = { selectedSection = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 3),
                    icon = { Icon(Icons.AutoMirrored.Filled.Notes, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("tab_keep_notes")
                ) {
                    Text(
                        "${if (isBn) "নোটস" else "Notes"} (${activeNotes.size})",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                SegmentedButton(
                    selected = selectedSection == 1,
                    onClick = { selectedSection = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 3),
                    icon = { Icon(Icons.Default.TaskAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("tab_good_tasks")
                ) {
                    Text(
                        "${if (isBn) "টাস্ক" else "Tasks"} ($pendingTaskCount)",
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                SegmentedButton(
                    selected = selectedSection == 2,
                    onClick = { selectedSection = 2 },
                    shape = SegmentedButtonDefaults.itemShape(2, 3),
                    icon = { Icon(Icons.Default.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("tab_reminders_agenda")
                ) {
                    val base = if (isBn) "অ্যালার্ট" else "Alerts"
                    val label = if (missedReminderCount > 0) "$base ($missedReminderCount!)" else "$base (${reminders.count { !it.isDismissed }})"
                    Text(label, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                }
            }

            if (selectedSection != 2) {
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(strings.searchHint) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Default.Close, contentDescription = strings.cancel)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().testTag("notes_tasks_search_input")
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            AnimatedContent(
                targetState = selectedSection,
                transitionSpec = {
                    (fadeIn(tween(220)) + scaleIn(initialScale = 0.985f, animationSpec = tween(220))) togetherWith
                        fadeOut(tween(140))
                },
                label = "notes_tasks_section",
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) { section ->
                when (section) {
                    0 -> NotesStudioTab(
                        activeNotes = activeNotes,
                        archivedNotes = archivedNotes,
                        trashedNotes = trashedNotes,
                        reminders = reminders,
                        searchQuery = searchQuery,
                        onOpenNote = { note ->
                            if (note.isLocked) {
                                pendingLockedNote = note
                            } else {
                                editingNote = note
                                showNoteEditor = true
                            }
                        },
                        onSaveNote = { n -> onSaveNote(n, false, emptyList()) },
                        onBulkUpdateNotes = onBulkUpdateNotes,
                        onDeleteNoteForever = onDeleteNoteForever
                    )

                    1 -> TasksProTab(
                        userId = userId,
                        tasks = tasks,
                        taskLists = taskLists,
                        reminders = reminders,
                        searchQuery = searchQuery,
                        selectedListId = selectedTaskListId,
                        onSelectListId = { selectedTaskListId = it },
                        onOpenTask = { task ->
                            editingTask = task
                            showTaskEditor = true
                        },
                        onToggleTaskCompleted = onToggleTaskCompleted,
                        onSaveTask = { t -> onSaveTask(t, emptyList()) },
                        onReorderTasks = onReorderTasks,
                        onDeleteTask = onDeleteTask,
                        onSaveTaskList = onSaveTaskList,
                        onDeleteTaskList = onDeleteTaskList
                    )

                    else -> RemindersAndCalendarTab(
                        reminders = reminders,
                        tasks = tasks,
                        nowMillis = now,
                        alertSoundPath = taskAlertSoundPath,
                        alertSoundName = taskAlertSoundName,
                        onPickCustomSound = {
                            val mp3Intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                                addCategory(Intent.CATEGORY_OPENABLE)
                                type = "audio/*"
                                putExtra(
                                    Intent.EXTRA_MIME_TYPES,
                                    arrayOf("audio/mpeg", "audio/mp3", "audio/x-mpeg", "audio/mp4", "audio/wav", "audio/ogg", "audio/*")
                                )
                                putExtra(Intent.EXTRA_LOCAL_ONLY, true)
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                    putExtra(
                                        DocumentsContract.EXTRA_INITIAL_URI,
                                        Uri.parse("content://com.android.providers.media.documents/root/audio_root")
                                    )
                                }
                            }
                            customAlertAudioLauncher.launch(mp3Intent)
                        },
                        onPickPhoneRingtone = {
                            val ringIntent = Intent(RingtoneManager.ACTION_RINGTONE_PICKER).apply {
                                putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
                                putExtra(
                                    RingtoneManager.EXTRA_RINGTONE_TITLE,
                                    if (isBn) "ফোনের রিংটোন / অ্যালার্ট সিলেক্ট করুন" else "Select Phone Ringtone / Alert"
                                )
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true)
                                putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                            }
                            ringtonePickerLauncher.launch(ringIntent)
                        },
                        onResetDefaultSound = onResetAlertSoundToDefault,
                        onSnoozeReminder = onSnoozeReminder,
                        onReschedule1Day = onRescheduleReminder1Day,
                        onDismissReminder = onDismissReminder,
                        onDeleteReminder = onDeleteReminder,
                        onToggleTask = onToggleTaskCompleted,
                        onOpenTask = { task ->
                            editingTask = task
                            showTaskEditor = true
                        }
                    )
                }
            }
        }

        // Contextual Extended Floating Action Button (Notes / Tasks / Exact Alert)
        ExtendedFloatingActionButton(
            onClick = {
                when (selectedSection) {
                    1 -> {
                        editingTask = null
                        showTaskEditor = true
                    }
                    2 -> {
                        showQuickAlertDialog = true
                    }
                    else -> {
                        editingNote = null
                        showNoteEditor = true
                    }
                }
            },
            icon = {
                Icon(
                    imageVector = when (selectedSection) {
                        2 -> Icons.Default.AlarmOn
                        else -> Icons.Default.Add
                    },
                    contentDescription = null
                )
            },
            text = {
                Text(
                    text = when (selectedSection) {
                        1 -> strings.addTask
                        2 -> if (isBn) "নতুন অ্যালার্ট" else "New Alert"
                        else -> strings.addNote
                    },
                    fontWeight = FontWeight.Bold
                )
            },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 18.dp)
                .testTag("add_note_or_task_btn")
        )
    }

    if (showQuickAlertDialog) {
        ReminderPickerDialog(
            userId = userId,
            targetType = "TASK",
            targetId = 0L,
            itemTitle = if (isBn) "কুইক রিমাইন্ডার অ্যালার্ট" else "Quick Reminder Alert",
            allowEditTitle = true,
            onSaveReminder = { rem ->
                onSaveReminder(rem)
                showQuickAlertDialog = false
            },
            onDismiss = { showQuickAlertDialog = false }
        )
    }

    pendingLockedNote?.let { locked ->
        PrivateNoteUnlockDialog(
            pinEnabled = pinEnabled,
            biometricEnabled = biometricEnabled,
            onVerifyPin = onVerifyPin,
            onSuccess = {
                editingNote = locked
                pendingLockedNote = null
                showNoteEditor = true
            },
            onDismiss = { pendingLockedNote = null }
        )
    }

    if (showNoteEditor) {
        val currentNoteId = editingNote?.id ?: 0L
        val noteReminders = remember(reminders, currentNoteId) {
            if (currentNoteId > 0L) reminders.filter { it.targetType == "NOTE" && it.targetId == currentNoteId && !it.isDismissed }
            else emptyList()
        }
        val versionsFlow = remember(currentNoteId) {
            if (currentNoteId > 0L) observeNoteVersions(currentNoteId) else null
        }
        val defaultTaskList = taskLists.firstOrNull { it.id == selectedTaskListId } ?: taskLists.firstOrNull()
        NoteEditorSheet(
            userId = userId,
            initial = editingNote,
            initialReminders = noteReminders,
            versionsFlow = versionsFlow,
            onRunAiAction = onRunNoteAiAction,
            onCreateTasksFromAi = { lines ->
                onCreateTasksFromAi(
                    lines,
                    defaultTaskList?.id ?: 1L,
                    defaultTaskList?.name ?: "My Tasks"
                )
            },
            onSaveReminder = onSaveReminder,
            onDeleteReminder = onDeleteReminder,
            onRestoreVersion = { ver ->
                if (currentNoteId > 0L) onRestoreNoteVersion(currentNoteId, ver)
            },
            onSave = { savedNote, pendingRems ->
                onSaveNote(savedNote, true, pendingRems)
                showNoteEditor = false
            },
            onDismiss = { showNoteEditor = false }
        )
    }

    if (showTaskEditor) {
        val currentTaskId = editingTask?.id ?: 0L
        val taskReminders = remember(reminders, currentTaskId) {
            if (currentTaskId > 0L) reminders.filter { it.targetType == "TASK" && it.targetId == currentTaskId && !it.isDismissed }
            else emptyList()
        }
        TaskDetailsSheet(
            userId = userId,
            initial = editingTask,
            taskLists = taskLists,
            initialReminders = taskReminders,
            onSaveReminder = onSaveReminder,
            onDeleteReminder = onDeleteReminder,
            onSave = { savedTask, pendingRems ->
                onSaveTask(savedTask, pendingRems)
                showTaskEditor = false
            },
            onDismiss = { showTaskEditor = false }
        )
    }
}

@Composable
private fun HeroMetricTile(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.09f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.3f)),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
