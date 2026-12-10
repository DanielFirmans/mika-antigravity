package com.wangzan101.mika.settings.ui.models

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.R
import com.wangzan101.mika.antigravity.AgyAuthPhase
import com.wangzan101.mika.antigravity.AgyPaths
import com.wangzan101.mika.antigravity.AgyUiState
import com.wangzan101.mika.i18n.tr
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.FooterNote
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.ListRow
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.MikaDialog
import com.wangzan101.mika.ui.components.MikaTextField
import com.wangzan101.mika.ui.components.RowChevron
import com.wangzan101.mika.ui.components.RowValue
import com.wangzan101.mika.ui.components.TileTone
import com.wangzan101.mika.ui.components.ValueTone
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType

class AntigravityActions(
    val startSignIn: () -> Unit = {},
    val submitCode: (String) -> Unit = {},
    val cancelSignIn: () -> Unit = {},
    val signOut: () -> Unit = {},
    val refreshModels: () -> Unit = {},
    val checkQuota: () -> Unit = {},
)

/**
 * Antigravity-only model account setup section. Uses official Google Antigravity CLI (`agy`)
 * OAuth sign-in inside Mika's bundled Linux sandbox; zero API keys required.
 */
@Composable
internal fun AntigravitySetupSection(
    agy: AgyUiState,
    actions: AntigravityActions,
    onOpenBrowser: (String) -> Unit,
) {
    val c = MikaTheme.colors
    val context = LocalContext.current
    var codeInput by remember { mutableStateOf("") }
    var confirmSignOut by remember { mutableStateOf(false) }

    GroupLabel(stringResource(R.string.agy_section_title))
    GroupCard {
        val statusText = when (val phase = agy.phase) {
            is AgyAuthPhase.Preparing -> phase.step
            is AgyAuthPhase.WaitingForCode -> stringResource(R.string.agy_status_waiting_code)
            AgyAuthPhase.SubmittingCode -> stringResource(R.string.agy_status_submitting)
            AgyAuthPhase.SignedIn -> stringResource(R.string.agy_status_signed_in)
            AgyAuthPhase.SignedOut -> stringResource(R.string.agy_status_signed_out)
        }
        val subtitle = agy.cliVersion?.let { ver -> stringResource(R.string.agy_cli_version, ver) }
            ?: stringResource(R.string.agy_account_subtitle)

        ListRow(MikaIcons.Spark, stringResource(R.string.agy_provider_name), subtitle, first = true) {
            when (agy.phase) {
                AgyAuthPhase.SignedIn -> RowValue(statusText, ValueTone.Ok, Modifier.testTag("agy-signed-in"))
                AgyAuthPhase.SignedOut -> RowValue(statusText, ValueTone.Bad, Modifier.testTag("agy-signed-out"))
                else -> RowValue(statusText)
            }
        }

        if (agy.signedIn) {
            val modelsSubtitle = if (agy.models.isEmpty()) stringResource(R.string.agy_models_empty)
            else stringResource(R.string.agy_models_count, agy.models.size)
            ListRow(
                MikaIcons.Refresh,
                stringResource(R.string.agy_refresh_models),
                subtitle = if (agy.refreshingModels) stringResource(R.string.models_listing) else modelsSubtitle,
                onClick = if (agy.refreshingModels) null else actions.refreshModels,
            ) {
                RowChevron()
            }

            ListRow(
                MikaIcons.Clock,
                stringResource(R.string.agy_check_quota),
                subtitle = when {
                    agy.quotaLoading -> stringResource(R.string.agy_checking_quota)
                    agy.quota != null -> agy.quota.summary
                    else -> stringResource(R.string.agy_check_quota_hint)
                },
                onClick = if (agy.quotaLoading) null else actions.checkQuota,
            ) {
                RowChevron()
            }

            ListRow(
                MikaIcons.Trash,
                stringResource(R.string.agy_sign_out),
                titleColor = c.bad,
                tone = TileTone.Bad,
                onClick = { confirmSignOut = true },
            )
        }
    }

    when (val phase = agy.phase) {
        AgyAuthPhase.SignedOut -> {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                MikaButton(
                    stringResource(R.string.agy_signin_button),
                    actions.startSignIn,
                    Modifier.fillMaxWidth().testTag("agy-signin-btn"),
                )
            }
            FooterNote(stringResource(R.string.agy_signin_hint))
        }

        is AgyAuthPhase.Preparing -> {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                MikaButton(
                    stringResource(R.string.cancel),
                    actions.cancelSignIn,
                    Modifier.fillMaxWidth().testTag("agy-cancel-btn"),
                    kind = ButtonKind.Secondary,
                    size = ButtonSize.Medium,
                )
            }
            FooterNote(phase.step)
        }

        is AgyAuthPhase.WaitingForCode, AgyAuthPhase.SubmittingCode -> {
            val authUrl = (phase as? AgyAuthPhase.WaitingForCode)?.authUrl.orEmpty()
            val busy = phase == AgyAuthPhase.SubmittingCode
            GroupCard(Modifier.padding(top = 8.dp)) {
                Column(Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(stringResource(R.string.agy_code_title), style = MikaType.BodyStrong, color = c.ink)
                    Text(
                        stringResource(R.string.agy_code_instructions),
                        Modifier.padding(top = 4.dp),
                        style = MikaType.Caption,
                        color = c.ink2,
                    )
                    Spacer(Modifier.height(10.dp))
                    MikaTextField(
                        value = codeInput,
                        onValueChange = { codeInput = it },
                        modifier = Modifier.fillMaxWidth().testTag("agy-code-input"),
                        singleLine = true,
                        enabled = !busy,
                        label = { Text(stringResource(R.string.agy_code_label)) },
                        placeholder = { Text(stringResource(R.string.agy_code_placeholder)) },
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MikaButton(
                            stringResource(R.string.agy_paste_code),
                            onClick = {
                                val pasted = readClipboardText(context)
                                if (pasted.isNullOrBlank()) {
                                    Toast.makeText(context, tr(R.string.agy_clipboard_empty), Toast.LENGTH_SHORT).show()
                                } else {
                                    codeInput = AgyPaths.extractOAuthCode(pasted) ?: pasted.trim()
                                }
                            },
                            modifier = Modifier.weight(1f),
                            kind = ButtonKind.Secondary,
                            size = ButtonSize.Medium,
                            enabled = !busy,
                        )
                        if (authUrl.isNotBlank()) {
                            MikaButton(
                                stringResource(R.string.agy_open_browser),
                                onClick = { onOpenBrowser(authUrl) },
                                modifier = Modifier.weight(1f),
                                kind = ButtonKind.Tonal,
                                size = ButtonSize.Medium,
                                enabled = !busy,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    MikaButton(
                        stringResource(if (busy) R.string.agy_status_submitting else R.string.agy_verify_code),
                        onClick = { actions.submitCode(codeInput) },
                        modifier = Modifier.fillMaxWidth().testTag("agy-verify-btn"),
                        enabled = !busy && codeInput.isNotBlank(),
                    )
                    Spacer(Modifier.height(6.dp))
                    MikaButton(
                        stringResource(R.string.cancel),
                        onClick = actions.cancelSignIn,
                        modifier = Modifier.fillMaxWidth(),
                        kind = ButtonKind.Text,
                        size = ButtonSize.Medium,
                    )
                }
            }
        }

        AgyAuthPhase.SignedIn -> Unit
    }

    agy.error?.takeIf { it.isNotBlank() }?.let { err ->
        FooterNote(err, Modifier.testTag("agy-error"), color = c.bad)
    }

    if (confirmSignOut) {
        MikaDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text(stringResource(R.string.agy_sign_out_title)) },
            text = { Text(stringResource(R.string.agy_sign_out_body)) },
            confirmButton = {
                TextButton(onClick = { confirmSignOut = false; actions.signOut() }) {
                    Text(stringResource(R.string.agy_sign_out), color = c.bad)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

private fun readClipboardText(context: Context): String? = runCatching {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return null
    cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
}.getOrNull()
