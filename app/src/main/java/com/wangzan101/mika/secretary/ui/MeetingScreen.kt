package com.wangzan101.mika.secretary.ui

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.obsidian.ObsidianMarkdown
import com.wangzan101.mika.secretary.MeetingManager
import com.wangzan101.mika.secretary.MeetingRecorderService
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.components.MikaTextField
import com.wangzan101.mika.ui.components.PageBackground
import com.wangzan101.mika.ui.components.RowChevron
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.components.TopBar
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch

/**
 * Personal Secretary Meeting Recorder screen: background WAV capture, Pause/Resume,
 * `"Tandai Poin Penting"` live bookmarking, offline transcription via Voice Packs,
 * structured AI minutes, Obsidian sync, TTS playback, and 1-tap Calendar export.
 */
@Composable
fun MeetingScreen(
    onBack: () -> Unit,
    onOpenVoicePacks: () -> Unit = {},
) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val manager = app.meetings
    val recState by MeetingRecorderService.state.collectAsState()
    val meetings by manager.store.meetings.collectAsState()
    val busyId by manager.busyMeetingId.collectAsState()
    val statusMsg by manager.statusMessage.collectAsState()
    val speaking by app.audioBriefing.speaking.collectAsState()
    val scope = rememberCoroutineScope()
    val c = MikaTheme.colors

    var meetingTitle by remember { mutableStateOf("") }
    var selectedId by remember { mutableStateOf<String?>(null) }
    var bookmarkDialogOpen by remember { mutableStateOf(false) }
    var bookmarkNote by remember { mutableStateOf("") }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            manager.startRecording(meetingTitle)
            meetingTitle = ""
        } else {
            Toast.makeText(context, tr(R.string.meeting_mic_required), Toast.LENGTH_SHORT).show()
        }
    }

    val selected = selectedId?.let { id -> meetings.firstOrNull { it.id == id } }
    if (selected != null) {
        BackHandler { selectedId = null }
    }

    PageBackground {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.navigationBars)) {
            TopBar(
                title = selected?.title ?: stringResource(R.string.meeting_title),
                navIcon = MikaIcons.Back,
                onNav = {
                    if (selected != null) selectedId = null else onBack()
                },
                navDescription = stringResource(R.string.back),
            )

            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
                if (selected == null) {
                    GroupLabel(stringResource(R.string.meeting_recorder_group))
                    GroupCard {
                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (recState.recording) {
                                Text(
                                    "${if (recState.paused) stringResource(R.string.meeting_status_paused) else stringResource(R.string.meeting_status_recording)} · ${MeetingManager.formatDuration(recState.elapsedMs)}",
                                    style = MikaType.BodyStrong,
                                    color = if (recState.paused) c.warn else c.accent,
                                )
                                LinearProgressIndicator(
                                    progress = { recState.level.coerceIn(0.05f, 1f) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                if (recState.bookmarks.isNotEmpty()) {
                                    Text(
                                        stringResource(R.string.meeting_bookmarks_count, recState.bookmarks.size),
                                        style = MikaType.Caption,
                                        color = c.ink2,
                                    )
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    MikaButton(
                                        stringResource(if (recState.paused) R.string.meeting_resume else R.string.meeting_pause),
                                        onClick = { manager.togglePause() },
                                        modifier = Modifier.weight(1f),
                                        kind = ButtonKind.Secondary,
                                        size = ButtonSize.Medium,
                                    )
                                    MikaButton(
                                        stringResource(R.string.meeting_bookmark),
                                        onClick = {
                                            bookmarkNote = ""
                                            bookmarkDialogOpen = true
                                        },
                                        modifier = Modifier.weight(1f),
                                        kind = ButtonKind.Tonal,
                                        size = ButtonSize.Medium,
                                    )
                                }
                                MikaButton(
                                    stringResource(R.string.meeting_stop_save),
                                    onClick = {
                                        scope.launch {
                                            val saved = manager.stopAndSave()
                                            if (saved != null) selectedId = saved.id
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                MikaTextField(
                                    value = meetingTitle,
                                    onValueChange = { meetingTitle = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    label = { Text(stringResource(R.string.meeting_title_hint)) },
                                )
                                MikaButton(
                                    stringResource(R.string.meeting_start_rec),
                                    onClick = {
                                        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                                            PackageManager.PERMISSION_GRANTED
                                        if (hasMic) {
                                            manager.startRecording(meetingTitle)
                                            meetingTitle = ""
                                        } else {
                                            micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }

                    GroupLabel(stringResource(R.string.meeting_history_group), Modifier.padding(top = 14.dp))
                    if (meetings.isEmpty()) {
                        GroupCard {
                            ListRow(
                                MikaIcons.Mic,
                                stringResource(R.string.meeting_empty_title),
                                subtitle = stringResource(R.string.meeting_empty_sub),
                                first = true,
                            )
                        }
                    } else {
                        GroupCard {
                            meetings.forEachIndexed { idx, rec ->
                                val sub = "${ObsidianMarkdown.formatDateTime(rec.startedAtMs)} · ${MeetingManager.formatDuration(rec.durationMs)}"
                                ListRow(
                                    MikaIcons.Mic,
                                    rec.title,
                                    subtitle = sub,
                                    first = idx == 0,
                                    onClick = { selectedId = rec.id },
                                ) { RowChevron() }
                            }
                        }
                    }
                } else {
                    val isBusy = busyId == selected.id
                    if (isBusy && statusMsg != null) {
                        GroupCard {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(statusMsg.orEmpty(), style = MikaType.BodyStrong, color = c.accent)
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MikaButton(
                            stringResource(R.string.meeting_transcribe_btn),
                            onClick = {
                                scope.launch {
                                    val res = manager.transcribeOffline(selected.id)
                                    if (res.isFailure) {
                                        val msg = res.exceptionOrNull()?.message.orEmpty()
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                        if (msg == tr(R.string.meeting_no_voice_pack)) onOpenVoicePacks()
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = !isBusy,
                            kind = ButtonKind.Secondary,
                            size = ButtonSize.Medium,
                        )
                        MikaButton(
                            stringResource(R.string.meeting_minutes_btn),
                            onClick = {
                                scope.launch {
                                    val res = manager.generateMinutes(selected.id)
                                    if (res.isFailure) {
                                        Toast.makeText(context, res.exceptionOrNull()?.message ?: "Error", Toast.LENGTH_LONG).show()
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = !isBusy,
                            size = ButtonSize.Medium,
                        )
                    }

                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MikaButton(
                            stringResource(R.string.meeting_sync_obsidian),
                            onClick = {
                                scope.launch {
                                    val ok = manager.syncToObsidian(selected.id)
                                    Toast.makeText(
                                        context,
                                        tr(if (ok) R.string.meeting_obsidian_ok else R.string.meeting_obsidian_missing),
                                        Toast.LENGTH_SHORT,
                                    ).show()
                                }
                            },
                            modifier = Modifier.weight(1f),
                            kind = ButtonKind.Secondary,
                            size = ButtonSize.Medium,
                        )
                        MikaButton(
                            stringResource(R.string.meeting_add_calendar),
                            onClick = { runCatching { context.startActivity(manager.calendarInsertIntent(selected)) } },
                            modifier = Modifier.weight(1f),
                            kind = ButtonKind.Secondary,
                            size = ButtonSize.Medium,
                        )
                    }

                    if (selected.minutesMarkdown.isNotBlank() || selected.transcript.isNotBlank()) {
                        MikaButton(
                            stringResource(if (speaking) R.string.briefing_stop_audio else R.string.briefing_play_audio),
                            onClick = {
                                if (speaking) app.audioBriefing.stop()
                                else app.audioBriefing.speak(selected.minutesMarkdown.ifBlank { selected.transcript })
                            },
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                            kind = ButtonKind.Tonal,
                            size = ButtonSize.Medium,
                        )
                    }

                    if (selected.bookmarks.isNotEmpty()) {
                        GroupLabel(stringResource(R.string.meeting_bookmarks_group), Modifier.padding(top = 12.dp))
                        GroupCard {
                            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                selected.bookmarks.forEach { b ->
                                    Text("[${MeetingManager.formatDuration(b.offsetMs)}] ${b.note}", style = MikaType.Caption, color = c.ink)
                                }
                            }
                        }
                    }

                    if (selected.minutesMarkdown.isNotBlank()) {
                        GroupLabel(stringResource(R.string.meeting_minutes_group), Modifier.padding(top = 12.dp))
                        GroupCard {
                            Text(selected.minutesMarkdown, Modifier.padding(14.dp), style = MikaType.Body, color = c.ink)
                        }
                    }

                    if (selected.transcript.isNotBlank()) {
                        GroupLabel(stringResource(R.string.meeting_transcript_group), Modifier.padding(top = 12.dp))
                        GroupCard {
                            Text(selected.transcript, Modifier.padding(14.dp), style = MikaType.Caption, color = c.ink2)
                        }
                    }

                    GroupCard(Modifier.padding(top = 14.dp)) {
                        ListRow(
                            MikaIcons.Trash,
                            stringResource(R.string.delete),
                            first = true,
                            titleColor = c.bad,
                            tone = TileTone.Bad,
                            onClick = {
                                manager.deleteMeeting(selected.id)
                                selectedId = null
                            },
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    if (bookmarkDialogOpen) {
        MikaDialog(
            onDismissRequest = { bookmarkDialogOpen = false },
            title = { Text(stringResource(R.string.meeting_bookmark)) },
            text = {
                MikaTextField(
                    value = bookmarkNote,
                    onValueChange = { bookmarkNote = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.meeting_bookmark_note_hint)) },
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    manager.addBookmark(bookmarkNote)
                    bookmarkDialogOpen = false
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { bookmarkDialogOpen = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}
