package tm.perde.feature.learn

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import tm.perde.core.midi.library.MusicLibrary
import tm.perde.core.ui.R as CoreR
import tm.perde.core.ui.components.Pill
import tm.perde.core.ui.components.RailIcon
import tm.perde.core.ui.theme.LocalPerdeColors

@Serializable
data object SongsRoute

data class SongRow(val id: String, val title: String, val composer: String, val level: Int, val stars: Int)

@HiltViewModel
class SongsViewModel @Inject constructor(catalog: SongCatalog, library: MusicLibrary) : ViewModel() {
    val rows: StateFlow<List<SongRow>> =
        combine(flow { emit(catalog.songs()) }, library.scores) { songs, scores ->
            songs.map { SongRow(it.id, it.title(), it.composer(), it.level, scores[it.id]?.stars ?: 0) }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())
}

@Composable
fun SongsScreen(
    onBack: () -> Unit,
    onOpen: (id: String) -> Unit,
    onOpenLibrary: () -> Unit,
    viewModel: SongsViewModel = hiltViewModel(),
) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    SongsContent(rows, onBack, onOpen, onOpenLibrary)
}

/** Reads like a concert programme: pieces in order of difficulty, two columns where they fit. */
@Composable
internal fun SongsContent(
    rows: List<SongRow>,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onOpenLibrary: () -> Unit,
) {
    val colors = LocalPerdeColors.current
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val direction = LocalLayoutDirection.current
    LazyVerticalGrid(
        columns = GridCells.Adaptive(330.dp),
        modifier = Modifier.fillMaxSize().background(colors.lacquer),
        contentPadding = PaddingValues(
            start = insets.calculateStartPadding(direction) + 16.dp,
            end = insets.calculateEndPadding(direction) + 16.dp,
            top = insets.calculateTopPadding() + 4.dp,
            bottom = insets.calculateBottomPadding() + 16.dp,
        ),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RailIcon(CoreR.drawable.ic_back, stringResource(R.string.back), onBack)
                Text(
                    stringResource(R.string.songs_title),
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.padding(start = 6.dp).weight(1f).semantics { heading() },
                )
                Pill(stringResource(R.string.my_music), onOpenLibrary, icon = CoreR.drawable.ic_library)
            }
        }
        for (level in 1..5) {
            val pieces = rows.filter { it.level == level }
            if (pieces.isEmpty()) continue
            item(key = "level$level", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    stringResource(levelName(level)),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.accent,
                    modifier = Modifier.padding(top = 18.dp, bottom = 2.dp).semantics { heading() },
                )
            }
            items(pieces, key = { it.id }) { Piece(it) { onOpen(it.id) } }
        }
    }
}

private fun levelName(level: Int) = when (level) {
    1 -> R.string.level_1
    2 -> R.string.level_2
    3 -> R.string.level_3
    4 -> R.string.level_4
    else -> R.string.level_5
}

@Composable
private fun Piece(row: SongRow, onOpen: () -> Unit) {
    val colors = LocalPerdeColors.current
    Column(Modifier.clickable(onClickLabel = stringResource(R.string.open_song), onClick = onOpen)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 62.dp).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LevelBars(row.level)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(
                    row.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    row.composer,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.textMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Stars(row.stars, 18)
        }
        HorizontalDivider(color = colors.panelLine.copy(alpha = 0.6f))
    }
}

/** Difficulty as rising piano keys, one to five. */
@Composable
private fun LevelBars(level: Int) {
    val colors = LocalPerdeColors.current
    val description = stringResource(R.string.level_description, level)
    Spacer(
        Modifier
            .size(width = 26.dp, height = 22.dp)
            .semantics { contentDescription = description }
            .drawBehind {
                val step = size.width / 5
                for (i in 0 until 5) {
                    val h = size.height * (0.36f + 0.16f * i)
                    drawRoundRect(
                        if (i < level) colors.accent else colors.panelLine,
                        Offset(i * step, size.height - h),
                        Size(step * 0.66f, h),
                        CornerRadius(1.5.dp.toPx()),
                    )
                }
            },
    )
}

@Composable
internal fun Stars(count: Int, sizeDp: Int, modifier: Modifier = Modifier) {
    val colors = LocalPerdeColors.current
    val description = stringResource(R.string.stars_description, count)
    Row(modifier.semantics(mergeDescendants = true) { contentDescription = description }) {
        for (i in 0 until 3) {
            Icon(
                painterResource(CoreR.drawable.ic_star),
                contentDescription = null,
                tint = if (i < count) colors.accent else colors.panelLine,
                modifier = Modifier.size(sizeDp.dp),
            )
        }
    }
}
