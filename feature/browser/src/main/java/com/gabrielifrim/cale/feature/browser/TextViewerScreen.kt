package com.gabrielifrim.cale.feature.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gabrielifrim.cale.core.domain.logic.FileSizeFormatter
import com.gabrielifrim.cale.core.ui.component.CaleCard
import com.gabrielifrim.cale.core.ui.component.CaleChoiceChip
import com.gabrielifrim.cale.core.ui.component.CaleIconButton
import com.gabrielifrim.cale.core.ui.component.CaleRadius
import com.gabrielifrim.cale.core.ui.component.CaleTextField
import com.gabrielifrim.cale.core.ui.icon.CaleIcons
import com.gabrielifrim.cale.core.ui.theme.CaleTheme

@Composable
fun TextViewerScreen(
    onBack: () -> Unit,
    viewModel: TextViewerViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val colors = CaleTheme.colors
    val typography = CaleTheme.typography

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            CaleIconButton(
                icon = CaleIcons.Back,
                contentDescription = stringResource(R.string.browser_back),
                onClick = onBack,
            )
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = state.content?.fileName ?: state.path.fileName,
                    style = typography.title.copy(color = colors.ink),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                state.content?.let { info ->
                    val count = state.lines.size
                    val lineLabel = pluralStringResource(R.plurals.viewer_line_count, count, count)
                    BasicText(
                        text = "${FileSizeFormatter.format(info.totalBytes)} · $lineLabel",
                        style = typography.readout.copy(color = colors.dim),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (!state.isLoading && state.content != null && !state.content!!.isBinary) {
            CaleTextField(
                value = state.searchQuery,
                onValueChange = viewModel::updateSearch,
                placeholder = stringResource(R.string.viewer_search_hint),
                leadingIcon = CaleIcons.Search,
                clearContentDescription = stringResource(R.string.browser_input_clear),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
            ) {
                CaleChoiceChip(
                    text = stringResource(R.string.viewer_wrap_lines),
                    selected = state.wrapLines,
                    onClick = viewModel::toggleWrap,
                )
                if (state.content?.isJson == true) {
                    CaleChoiceChip(
                        text = stringResource(R.string.viewer_pretty_json),
                        selected = state.prettyJson,
                        onClick = viewModel::togglePrettyJson,
                    )
                }
                if (state.searchQuery.isNotBlank()) {
                    val hits = state.matchLineIndices.size
                    val hitText = if (hits == 0) {
                        stringResource(R.string.browser_search_results_empty)
                    } else {
                        pluralStringResource(R.plurals.browser_search_results, hits, hits)
                    }
                    BasicText(
                        text = hitText,
                        style = typography.readout.copy(color = colors.accent),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        if (state.content?.isTruncated == true) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(CaleRadius.Inner)
                    .background(colors.surface2)
                    .border(1.dp, colors.semArchive, CaleRadius.Inner)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                BasicText(
                    text = stringResource(R.string.viewer_truncated_notice),
                    style = typography.readout.copy(color = colors.semArchive),
                )
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when {
                state.isLoading -> {
                    CaleCard(modifier = Modifier.fillMaxWidth()) {
                        BasicText(
                            text = stringResource(R.string.viewer_loading),
                            style = typography.body.copy(color = colors.ink2),
                        )
                    }
                }
                state.loadFailed -> {
                    CaleCard(borderColor = colors.danger, modifier = Modifier.fillMaxWidth()) {
                        BasicText(
                            text = stringResource(R.string.viewer_error_read),
                            style = typography.body.copy(color = colors.danger),
                        )
                    }
                }
                state.content?.isBinary == true -> {
                    CaleCard(modifier = Modifier.fillMaxWidth()) {
                        BasicText(
                            text = stringResource(R.string.viewer_binary_notice),
                            style = typography.body.copy(color = colors.ink2),
                        )
                    }
                }
                else -> {
                    val lines = remember(state.displayedText) { state.lines }
                    val query = state.searchQuery.trim()
                    val horizontalScroll = rememberScrollState()
                    val codeModifier = if (state.wrapLines) {
                        Modifier.fillMaxSize()
                    } else {
                        Modifier.fillMaxSize().horizontalScroll(horizontalScroll)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CaleRadius.Outer)
                            .background(colors.recess)
                            .border(1.dp, colors.edgeSubtle, CaleRadius.Outer)
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 24.dp),
                            modifier = codeModifier,
                        ) {
                            itemsIndexed(lines) { index, line ->
                                val isMatch = query.isNotEmpty() && line.contains(query, ignoreCase = true)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(if (isMatch) colors.accentTint else colors.recess)
                                        .padding(vertical = 2.dp, horizontal = 4.dp),
                                ) {
                                    BasicText(
                                        text = (index + 1).toString(),
                                        style = typography.readout.copy(
                                            color = if (isMatch) colors.accent else colors.dim,
                                            textAlign = TextAlign.End,
                                        ),
                                        modifier = Modifier.width(38.dp),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    BasicText(
                                        text = line.ifEmpty { " " },
                                        style = typography.readout.copy(color = colors.ink),
                                        softWrap = state.wrapLines,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
