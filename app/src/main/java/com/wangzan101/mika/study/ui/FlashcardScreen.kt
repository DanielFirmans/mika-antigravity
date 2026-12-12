package com.wangzan101.mika.study.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.study.FlashcardDeck
import com.wangzan101.mika.toolkit.ui.ToolkitInputField
import com.wangzan101.mika.toolkit.ui.ToolkitModalDialog
import com.wangzan101.mika.toolkit.ui.ToolkitPillChip
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.components.mikaPressClickable
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaSpace
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch

@Composable
fun FlashcardScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val manager = remember { app.flashcards }
    val state by manager.state.collectAsState()
    val scope = rememberCoroutineScope()
    val c = MikaTheme.colors

    var studyingDeckId by remember { mutableStateOf<String?>(null) }
    var cardIndex by remember { mutableIntStateOf(0) }
    var flipped by remember { mutableStateOf(false) }

    var showGenerateModal by remember { mutableStateOf(false) }
    var addCardDeck by remember { mutableStateOf<FlashcardDeck?>(null) }

    val activeDeck = state.decks.firstOrNull { it.id == studyingDeckId }
    if (activeDeck != null) {
        BackHandler { studyingDeckId = null }
    }

    PageScaffold(
        title = activeDeck?.title ?: stringResource(R.string.fc_title),
        onBack = { if (activeDeck != null) studyingDeckId = null else onBack() },
    ) {
        if (activeDeck == null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MikaButton(
                    text = stringResource(R.string.fc_generate_btn),
                    onClick = { showGenerateModal = true },
                    kind = ButtonKind.Primary,
                    size = ButtonSize.Small,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(MikaSpace.S16))
            GroupLabel("${stringResource(R.string.fc_decks_heading)} (${state.decks.size})")
            GroupCard {
                if (state.decks.isEmpty()) {
                    Text(stringResource(R.string.fc_empty), style = MikaType.Caption, color = c.ink3, modifier = Modifier.padding(16.dp))
                } else {
                    val now = System.currentTimeMillis()
                    state.decks.forEachIndexed { idx, deck ->
                        val dueCount = deck.cards.count { it.nextDueAtMs <= now }
                        ListRow(
                            icon = MikaIcons.Book,
                            tone = if (dueCount > 0) TileTone.Accent else TileTone.Ok,
                            title = deck.title,
                            subtitle = "${deck.cards.size} kartu • $dueCount siap review",
                            first = idx == 0,
                            onClick = {
                                studyingDeckId = deck.id
                                cardIndex = 0
                                flipped = false
                            },
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                ToolkitPillChip(label = "+ Card", onClick = { addCardDeck = deck })
                                Icon(
                                    imageVector = MikaIcons.Trash,
                                    contentDescription = stringResource(R.string.delete),
                                    tint = c.bad,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .mikaPressClickable(clipShape = MikaShapes.Pill) { manager.store.deleteDeck(deck.id) }
                                        .padding(1.dp),
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val now = System.currentTimeMillis()
            val queue = remember(activeDeck) {
                val due = activeDeck.cards.filter { it.nextDueAtMs <= now }
                due.ifEmpty { activeDeck.cards }
            }
            val currentCard = queue.getOrNull(cardIndex.coerceIn(0, (queue.size - 1).coerceAtLeast(0)))

            if (currentCard == null) {
                GroupCard {
                    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(stringResource(R.string.fc_deck_empty), style = MikaType.Body, color = c.ink2)
                        MikaButton(text = "+ Card", onClick = { addCardDeck = activeDeck }, kind = ButtonKind.Primary, size = ButtonSize.Small)
                    }
                }
            } else {
                Text("${cardIndex + 1} / ${queue.size}", style = MikaType.Caption, color = c.ink3)
                Spacer(Modifier.height(8.dp))
                GroupCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .mikaPressClickable(clipShape = MikaShapes.Card) { flipped = !flipped }
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = if (flipped) stringResource(R.string.fc_answer_label) else stringResource(R.string.fc_question_label),
                            style = MikaType.Label,
                            color = c.accent,
                        )
                        Text(
                            text = if (flipped) currentCard.back else currentCard.front,
                            style = MikaType.Title,
                            color = c.ink,
                        )
                        if (!flipped) {
                            Text(stringResource(R.string.fc_tap_flip), style = MikaType.Caption, color = c.ink3)
                        }
                    }
                }
                Spacer(Modifier.height(MikaSpace.S16))
                if (!flipped) {
                    MikaButton(
                        text = stringResource(R.string.fc_show_answer),
                        onClick = { flipped = true },
                        kind = ButtonKind.Primary,
                        size = ButtonSize.Large,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            1 to stringResource(R.string.fc_rate_again),
                            2 to stringResource(R.string.fc_rate_hard),
                            3 to stringResource(R.string.fc_rate_good),
                            4 to stringResource(R.string.fc_rate_easy),
                        ).forEach { (q, lbl) ->
                            MikaButton(
                                text = lbl,
                                onClick = {
                                    manager.store.reviewCard(activeDeck.id, currentCard.id, q)
                                    flipped = false
                                    cardIndex = if (cardIndex + 1 >= queue.size) 0 else cardIndex + 1
                                },
                                kind = if (q >= 3) ButtonKind.Primary else ButtonKind.Secondary,
                                size = ButtonSize.Small,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }

    if (showGenerateModal) {
        var deckTitle by remember { mutableStateOf("") }
        var notes by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }

        val pickOcrImg = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                busy = true
                scope.launch {
                    val txt = manager.ocrImageUri(context, uri)
                    busy = false
                    if (txt.isNotBlank()) notes = if (notes.isBlank()) txt else "$notes\n$txt"
                }
            }
        }

        ToolkitModalDialog(onDismissRequest = { if (!busy) showGenerateModal = false }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.fc_generate_btn), style = MikaType.Title.copy(fontWeight = FontWeight.SemiBold), color = c.ink)
                ToolkitInputField(value = deckTitle, onValueChange = { deckTitle = it }, hint = stringResource(R.string.fc_deck_title_hint))
                ToolkitInputField(value = notes, onValueChange = { notes = it }, hint = stringResource(R.string.fc_notes_hint), singleLine = false, minHeightDp = 110)
                MikaButton(
                    text = if (busy) stringResource(R.string.tk_loading) else stringResource(R.string.tk_scan_pick_photo),
                    onClick = { if (!busy) pickOcrImg.launch("image/*") },
                    kind = ButtonKind.Secondary,
                    size = ButtonSize.Small,
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    MikaButton(text = stringResource(R.string.cancel), onClick = { showGenerateModal = false }, kind = ButtonKind.Text, size = ButtonSize.Small, enabled = !busy)
                    MikaButton(
                        text = if (busy) stringResource(R.string.tk_loading) else stringResource(R.string.fc_create_deck),
                        onClick = {
                            if (!busy && notes.isNotBlank()) {
                                busy = true
                                scope.launch {
                                    val dk = manager.generateDeckFromText(deckTitle, notes)
                                    busy = false
                                    showGenerateModal = false
                                    Toast.makeText(context, "${dk.title}: ${dk.cards.size} cards", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        kind = ButtonKind.Primary,
                        size = ButtonSize.Small,
                        enabled = !busy && notes.isNotBlank(),
                    )
                }
            }
        }
    }

    addCardDeck?.let { dk ->
        var front by remember { mutableStateOf("") }
        var back by remember { mutableStateOf("") }
        ToolkitModalDialog(onDismissRequest = { addCardDeck = null }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${dk.title} • + Card", style = MikaType.Title, color = c.ink)
                ToolkitInputField(value = front, onValueChange = { front = it }, hint = stringResource(R.string.fc_question_label))
                ToolkitInputField(value = back, onValueChange = { back = it }, hint = stringResource(R.string.fc_answer_label))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    MikaButton(text = stringResource(R.string.cancel), onClick = { addCardDeck = null }, kind = ButtonKind.Text, size = ButtonSize.Small)
                    MikaButton(
                        text = stringResource(R.string.save),
                        onClick = {
                            if (front.isNotBlank() && back.isNotBlank()) {
                                manager.store.addCard(dk.id, front, back)
                                addCardDeck = null
                            }
                        },
                        kind = ButtonKind.Primary,
                        size = ButtonSize.Small,
                        enabled = front.isNotBlank() && back.isNotBlank(),
                    )
                }
            }
        }
    }
}
