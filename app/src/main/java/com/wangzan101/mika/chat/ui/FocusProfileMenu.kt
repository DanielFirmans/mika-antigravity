package com.wangzan101.mika.chat.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.core.prompt.PersonaPrompt
import com.wangzan101.mika.settings.AnswerStylePreset
import com.wangzan101.mika.settings.FocusProfile
import com.wangzan101.mika.settings.assistant
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.components.MikaTextField
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import com.wangzan101.mika.ui.theme.WordmarkWeight

/** Resolves the active assistant nickname from PersonaStore, defaulting to "Mika". */
@Composable
fun rememberAssistantNickname(): String {
    val context = LocalContext.current
    val app = context.applicationContext as? MikaApp ?: return PersonaPrompt.DEFAULT_NICKNAME
    val personas by app.personas.personas.collectAsState()
    val activeId by app.personas.activeId.collectAsState()
    return remember(personas, activeId) {
        val active = activeId?.let { id -> personas.firstOrNull { it.id == id } }
        active?.assistant ?: PersonaPrompt.DEFAULT_NICKNAME
    }
}

/**
 * Clickable drawer header identity (`<Nickname> · <Work/Private> ⌄`) that opens a structured
 * focus-profile card with per-profile 3-dot menu (Edit Name, Custom Answer Style, red Delete)
 * and a bottom `+` add button.
 */
@Composable
internal fun DrawerIdentitySwitcher(
    nickname: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = context.applicationContext as? MikaApp
    val store = app?.focusProfiles
    val c = MikaTheme.colors

    if (store == null) {
        Text(nickname, modifier, style = MikaType.Title.copy(fontWeight = WordmarkWeight), color = c.ink, maxLines = 1)
        return
    }

    val profiles by store.profiles.collectAsState()
    val activeId by store.activeId.collectAsState()
    val active = remember(profiles, activeId) {
        profiles.firstOrNull { it.id == activeId } ?: profiles.firstOrNull()
    }

    var menuExpanded by remember { mutableStateOf(false) }
    var editingNameFor by remember { mutableStateOf<FocusProfile?>(null) }
    var editingStyleFor by remember { mutableStateOf<FocusProfile?>(null) }
    var addingProfile by remember { mutableStateOf(false) }

    Box(modifier) {
        Row(
            Modifier
                .clip(MikaShapes.Chip)
                .clickable(role = Role.Button) { menuExpanded = true }
                .padding(horizontal = 6.dp, vertical = 4.dp)
                .testTag("drawer-identity-switcher"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(
                nickname,
                style = MikaType.Title.copy(fontWeight = WordmarkWeight),
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 110.dp),
            )
            active?.let { profile ->
                Text(
                    profile.name,
                    style = MikaType.Hint.copy(fontWeight = FontWeight.Medium),
                    color = c.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(c.accentSoft)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Icon(MikaIcons.Down, null, Modifier.size(13.dp), tint = c.ink3)
        }

        DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
            modifier = Modifier
                .widthIn(min = 230.dp, max = 270.dp)
                .background(c.surface, RoundedCornerShape(18.dp))
                .border(1.dp, c.edge, RoundedCornerShape(18.dp))
                .testTag("focus-profile-menu"),
            shape = RoundedCornerShape(18.dp),
            containerColor = c.surface,
        ) {
            profiles.forEachIndexed { idx, profile ->
                val isSelected = profile.id == active?.id
                var rowMenuOpen by remember(profile.id) { mutableStateOf(false) }
                if (idx > 0) {
                    HorizontalDivider(color = c.hair, thickness = 0.75.dp)
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (isSelected) c.accentSoft.copy(alpha = 0.45f) else c.surface)
                        .clickable {
                            store.setActive(profile.id)
                            menuExpanded = false
                        }
                        .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "$nickname · ${profile.name}",
                            style = MikaType.Body.copy(fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium),
                            color = if (isSelected) c.accent else c.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val styleSummary = stylePresetLabel(profile.stylePreset)
                        Text(
                            text = styleSummary,
                            style = MikaType.Micro,
                            color = c.ink3,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box {
                        Box(
                            Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .clickable { rowMenuOpen = true }
                                .testTag("focus-more-${profile.id}"),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(MikaIcons.More, stringResource(R.string.focus_more_options), Modifier.size(16.dp), tint = c.ink2)
                        }
                        DropdownMenu(
                            expanded = rowMenuOpen,
                            onDismissRequest = { rowMenuOpen = false },
                            modifier = Modifier
                                .background(c.surface, RoundedCornerShape(18.dp))
                                .border(1.dp, c.edge, RoundedCornerShape(18.dp)),
                            shape = RoundedCornerShape(18.dp),
                            containerColor = c.surface,
                        ) {
                            DropdownMenuItem(
                                leadingIcon = { Icon(MikaIcons.Edit, null, Modifier.size(18.dp), tint = c.ink2) },
                                text = { Text(stringResource(R.string.focus_menu_edit), style = MikaType.Body, color = c.ink) },
                                onClick = {
                                    rowMenuOpen = false
                                    menuExpanded = false
                                    editingNameFor = profile
                                },
                            )
                            HorizontalDivider(color = c.hair, thickness = 0.75.dp)
                            DropdownMenuItem(
                                leadingIcon = { Icon(MikaIcons.Archive, null, Modifier.size(18.dp), tint = c.ink2) },
                                text = { Text(stringResource(R.string.focus_menu_customize), style = MikaType.Body, color = c.ink) },
                                onClick = {
                                    rowMenuOpen = false
                                    menuExpanded = false
                                    editingStyleFor = profile
                                },
                            )
                            HorizontalDivider(color = c.hair, thickness = 0.75.dp)
                            DropdownMenuItem(
                                leadingIcon = { Icon(MikaIcons.Trash, null, Modifier.size(18.dp), tint = c.bad) },
                                text = {
                                    Text(
                                        stringResource(R.string.focus_delete),
                                        style = MikaType.Body.copy(fontWeight = FontWeight.Medium),
                                        color = c.bad,
                                    )
                                },
                                onClick = {
                                    rowMenuOpen = false
                                    if (profiles.size <= 1) {
                                        Toast.makeText(context, R.string.focus_delete_last_error, Toast.LENGTH_SHORT).show()
                                    } else {
                                        store.delete(profile.id)
                                    }
                                },
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = c.hair, thickness = 0.75.dp)
            Box(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        menuExpanded = false
                        addingProfile = true
                    }
                    .padding(vertical = 12.dp)
                    .testTag("focus-add-profile"),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(MikaIcons.Plus, stringResource(R.string.focus_add), Modifier.size(18.dp), tint = c.accent)
                    Text(stringResource(R.string.focus_add), style = MikaType.Label, color = c.accent)
                }
            }
        }
    }

    editingNameFor?.let { target ->
        var nameInput by remember(target.id) { mutableStateOf(target.name) }
        MikaDialog(
            onDismissRequest = { editingNameFor = null },
            title = { Text(stringResource(R.string.focus_edit_name)) },
            text = {
                MikaTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    singleLine = true,
                    label = { Text(stringResource(R.string.focus_name_label)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = nameInput.isNotBlank(),
                    onClick = {
                        store.rename(target.id, nameInput)
                        editingNameFor = null
                    },
                ) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { editingNameFor = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    editingStyleFor?.let { target ->
        FocusStyleDialog(
            title = "$nickname · ${target.name}",
            initialPreset = target.stylePreset,
            initialInstructions = target.customInstructions,
            initialName = null,
            onDismiss = { editingStyleFor = null },
            onSave = { _, preset, instructions ->
                store.updateStyle(target.id, preset, instructions)
                editingStyleFor = null
            },
        )
    }

    if (addingProfile) {
        FocusStyleDialog(
            title = stringResource(R.string.focus_add),
            initialPreset = AnswerStylePreset.Balanced,
            initialInstructions = "",
            initialName = "",
            onDismiss = { addingProfile = false },
            onSave = { name, preset, instructions ->
                store.add(name, preset, instructions, activate = true)
                addingProfile = false
            },
        )
    }
}

@Composable
private fun stylePresetLabel(preset: AnswerStylePreset): String = stringResource(
    when (preset) {
        AnswerStylePreset.Balanced -> R.string.focus_style_balanced
        AnswerStylePreset.FastConcise -> R.string.focus_style_fast
        AnswerStylePreset.LongDetailed -> R.string.focus_style_detailed
        AnswerStylePreset.StepByStep -> R.string.focus_style_explain
        AnswerStylePreset.Custom -> R.string.focus_style_custom
    },
)

@Composable
private fun FocusStyleDialog(
    title: String,
    initialPreset: AnswerStylePreset,
    initialInstructions: String,
    initialName: String?,
    onDismiss: () -> Unit,
    onSave: (name: String, preset: AnswerStylePreset, instructions: String) -> Unit,
) {
    val c = MikaTheme.colors
    var name by remember { mutableStateOf(initialName.orEmpty()) }
    var preset by remember { mutableStateOf(initialPreset) }
    var instructions by remember { mutableStateOf(initialInstructions) }

    MikaDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (initialName != null) {
                    MikaTextField(
                        value = name,
                        onValueChange = { name = it },
                        singleLine = true,
                        label = { Text(stringResource(R.string.focus_name_label)) },
                        placeholder = { Text(stringResource(R.string.focus_name_hint)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(stringResource(R.string.focus_style_pick), style = MikaType.Label, color = c.ink2)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AnswerStylePreset.entries.forEach { option ->
                        val selected = option == preset
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(MikaShapes.Chip)
                                .background(if (selected) c.accentSoft else c.fill)
                                .clickable { preset = option }
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                stylePresetLabel(option),
                                style = MikaType.Caption.copy(fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal),
                                color = if (selected) c.accent else c.ink,
                            )
                            if (selected) Icon(MikaIcons.Check, null, Modifier.size(16.dp), tint = c.accent)
                        }
                    }
                }
                Spacer(Modifier.height(2.dp))
                MikaTextField(
                    value = instructions,
                    onValueChange = { instructions = it },
                    minLines = 3,
                    maxLines = 5,
                    label = { Text(stringResource(R.string.focus_instructions_label)) },
                    placeholder = { Text(stringResource(R.string.focus_instructions_hint)) },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = initialName == null || name.isNotBlank(),
                onClick = { onSave(name.trim(), preset, instructions) },
            ) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
