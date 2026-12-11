package com.wangzan101.mika.docfinder.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wangzan101.mika.MikaApp
import com.wangzan101.mika.R
import com.wangzan101.mika.docfinder.DocCategory
import com.wangzan101.mika.docfinder.IndexedDocument
import com.wangzan101.mika.ui.components.ButtonKind
import com.wangzan101.mika.ui.components.ButtonSize
import com.wangzan101.mika.ui.components.GroupCard
import com.wangzan101.mika.ui.components.GroupLabel
import com.wangzan101.mika.ui.components.MikaButton
import com.wangzan101.mika.ui.components.PageScaffold
import com.wangzan101.mika.ui.theme.MikaIcons
import com.wangzan101.mika.ui.theme.MikaShapes
import com.wangzan101.mika.ui.theme.MikaSpace
import com.wangzan101.mika.ui.theme.MikaTheme
import com.wangzan101.mika.ui.theme.MikaType
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun DocFinderScreen(
    onBack: () -> Unit,
    onAskMikaAboutFile: (IndexedDocument) -> Unit = {},
) {
    val context = LocalContext.current
    val app = context.applicationContext as MikaApp
    val manager = remember { app.docFinder }
    val state by manager.state.collectAsState()
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(DocCategory.All) }
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        manager.refreshIndex(force = state.items.isEmpty())
    }

    val results = remember(state.items, query, category) {
        val q = query.trim().lowercase(Locale.ROOT)
        state.items.asSequence()
            .filter { category == DocCategory.All || it.category == category }
            .filter { doc ->
                q.isEmpty() ||
                    doc.name.lowercase(Locale.ROOT).contains(q) ||
                    doc.extension == q ||
                    doc.folderLabel.lowercase(Locale.ROOT).contains(q)
            }
            .take(80)
            .toList()
    }

    PageScaffold(
        title = stringResource(R.string.docfinder_title),
        onBack = onBack,
    ) {
        GroupCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(MikaSpace.S16),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MikaShapes.Chip)
                        .background(MikaTheme.colors.fill)
                        .padding(horizontal = 12.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(MikaIcons.Search, contentDescription = null, modifier = Modifier.size(18.dp), tint = MikaTheme.colors.ink3)
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) {
                            Text(
                                text = stringResource(R.string.docfinder_search_hint),
                                style = MikaType.Body,
                                color = MikaTheme.colors.ink3,
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            textStyle = MikaType.Body.copy(color = MikaTheme.colors.ink),
                            cursorBrush = SolidColor(MikaTheme.colors.accent),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (query.isNotEmpty()) {
                        Icon(
                            imageVector = MikaIcons.Close,
                            contentDescription = null,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { query = "" },
                            tint = MikaTheme.colors.ink3,
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    DocCategory.entries.forEach { cat ->
                        val selected = category == cat
                        Text(
                            text = categoryLabel(cat),
                            style = MikaType.Label,
                            color = if (selected) MikaTheme.colors.onAccent else MikaTheme.colors.ink,
                            modifier = Modifier
                                .clip(MikaShapes.Pill)
                                .background(if (selected) MikaTheme.colors.accent else MikaTheme.colors.fill)
                                .clickable { category = cat }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GroupLabel(stringResource(R.string.docfinder_results_count, results.size, state.totalIndexed))
            if (state.scanning) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                MikaButton(
                    text = stringResource(R.string.docfinder_refresh),
                    onClick = { scope.launch { manager.refreshIndex(force = true) } },
                    kind = ButtonKind.Text,
                    size = ButtonSize.Small,
                )
            }
        }

        notice?.let { msg ->
            Text(
                text = msg,
                style = MikaType.Caption,
                color = MikaTheme.colors.warn,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }

        if (results.isEmpty()) {
            GroupCard {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp, horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.docfinder_empty),
                        style = MikaType.Body,
                        color = MikaTheme.colors.ink3,
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(MikaSpace.S12)) {
                results.forEach { doc ->
                    DocItemCard(
                        doc = doc,
                        onOpen = {
                            if (!manager.openFile(context, doc)) {
                                notice = context.getString(R.string.docfinder_open_unavailable, doc.path)
                            }
                        },
                        onShare = { manager.shareFile(context, doc) },
                        onAskMika = { onAskMikaAboutFile(doc) },
                    )
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun DocItemCard(
    doc: IndexedDocument,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onAskMika: () -> Unit,
) {
    val c = MikaTheme.colors
    GroupCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(MikaSpace.S16),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(MikaShapes.Tile)
                        .background(c.accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = doc.extension.uppercase(Locale.ROOT).take(4).ifEmpty { "FILE" },
                        style = MikaType.Micro.copy(fontWeight = FontWeight.Bold),
                        color = c.accent,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc.name,
                        style = MikaType.BodyStrong,
                        color = c.ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${formatFileSize(doc.sizeBytes)} • ${doc.folderLabel}",
                        style = MikaType.Caption,
                        color = c.ink3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (doc.contentUri != null) {
                    MikaButton(
                        text = stringResource(R.string.docfinder_open),
                        onClick = onOpen,
                        kind = ButtonKind.Tonal,
                        size = ButtonSize.Small,
                    )
                    MikaButton(
                        text = stringResource(R.string.docfinder_share),
                        onClick = onShare,
                        kind = ButtonKind.Text,
                        size = ButtonSize.Small,
                    )
                }
                MikaButton(
                    text = stringResource(R.string.docfinder_ask_mika),
                    onClick = onAskMika,
                    kind = ButtonKind.Primary,
                    size = ButtonSize.Small,
                )
            }
        }
    }
}

@Composable
private fun categoryLabel(cat: DocCategory): String = stringResource(
    when (cat) {
        DocCategory.All -> R.string.docfinder_cat_all
        DocCategory.Document -> R.string.docfinder_cat_doc
        DocCategory.Apk -> R.string.docfinder_cat_apk
        DocCategory.Archive -> R.string.docfinder_cat_archive
        DocCategory.Video -> R.string.docfinder_cat_video
        DocCategory.Audio -> R.string.docfinder_cat_audio
        DocCategory.Image -> R.string.docfinder_cat_image
    }
)

private fun formatFileSize(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
    return String.format(Locale.US, "%.2f GB", mb / 1024.0)
}
