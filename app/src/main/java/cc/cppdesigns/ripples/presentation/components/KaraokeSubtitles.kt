package cc.cppdesigns.ripples.presentation.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cc.cppdesigns.ripples.domain.model.SubtitleSegment

/**
 * Spotify-style lyric view. The active line is highlighted and shows an
 * intra-line progress bar; tapping any line interrupts playback and resumes
 * from it (via [onLineTapped]). Auto-scrolls to keep the active line visible.
 */
@Composable
fun KaraokeSubtitles(
    segments: List<SubtitleSegment>,
    activeIndex: Int,
    segmentProgress: Float,
    onLineTapped: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()

    LaunchedEffect(activeIndex) {
        if (activeIndex in segments.indices) {
            listState.animateScrollToItem(activeIndex)
        }
    }

    LazyColumn(state = listState, modifier = modifier.fillMaxWidth()) {
        itemsIndexed(segments, key = { _, s -> s.index }) { index, segment ->
            val isActive = index == activeIndex
            val color by animateColorAsState(
                targetValue = if (isActive) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                },
                label = "lineColor",
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onLineTapped(index) }
                    .padding(vertical = 10.dp),
            ) {
                Text(
                    text = segment.text,
                    color = color,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                    style = if (isActive) {
                        MaterialTheme.typography.headlineSmall
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                )
                if (isActive) {
                    LinearProgressIndicator(
                        progress = { segmentProgress.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                    )
                }
            }
        }
    }
}
