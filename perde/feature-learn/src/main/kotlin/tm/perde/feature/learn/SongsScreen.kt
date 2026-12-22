package tm.perde.feature.learn

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.text.Normalizer
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import tm.perde.core.midi.library.MidiImporter
import tm.perde.core.midi.library.MusicLibrary
import tm.perde.core.ui.R as CoreR
import tm.perde.core.ui.components.CoverArt
import tm.perde.core.ui.components.Motif
import tm.perde.core.ui.components.Pill
import tm.perde.core.ui.components.RailIcon
import tm.perde.core.ui.components.TogglePill
import tm.perde.core.ui.components.sceneClock
import tm.perde.core.ui.components.springy
import tm.perde.core.ui.preferences.PreferencesRepository
import tm.perde.core.ui.theme.LocalPerdeColors
import tm.perde.core.ui.theme.TitleFace
import tm.perde.feature.learn.game.GameViewModel

@Serializable
data object SongsRoute

data class SongRow(
    val id: String,
    val title: String,
    val composer: String,
    val level: Int,
    val stars: Int,
    val kind: SongKind = SongKind.Favorites,
    val seconds: Int = 0,
    val motif: Motif? = null,
    val favorite: Boolean = false,
    /** When it was last opened; 0 for never. */
    val openedAt: Long = 0,
    val searchable: String = "$title\n$composer",
)

data class ImportState(val busy: Boolean = false, val failed: Boolean = false, val opened: String? = null)

@HiltViewModel
class SongsViewModel @Inject constructor(
    catalog: SongCatalog,
    private val library: MusicLibrary,
    private val importer: MidiImporter,
    preferences: PreferencesRepository,
) : ViewModel() {
    val rows: StateFlow<List<SongRow>> =
        combine(flow { emit(catalog.songs()) }, library.scores, library.marks) { songs, scores, marks ->
            songs.map {
                val stars = maxOf(scores[it.id]?.stars ?: 0, scores[it.id + GameViewModel.EASY]?.stars ?: 0)
                val mark = marks[it.id]
                SongRow(
                    it.id, it.title(), it.composer(), it.level, stars, it.kind, it.seconds, it.motif,
                    mark?.favorite == true, mark?.openedAt ?: 0, it.searchable,
                )
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val calm: StateFlow<Boolean> = preferences.preferences.map { it.reduceMotion }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    private val _import = MutableStateFlow(ImportState())
    val import: StateFlow<ImportState> = _import

    fun open(uri: Uri) {
        _import.value = ImportState(busy = true)
        viewModelScope.launch {
            val item = importer.import(uri)
            _import.value = ImportState(failed = item == null, opened = item?.let(MusicLibrary::songId))
        }
    }

    fun setFavorite(id: String, favorite: Boolean) {
        viewModelScope.launch { library.setFavorite(id, favorite) }
    }

    fun importHandled() = _import.update { ImportState() }
}

@Composable
fun SongsScreen(
    onBack: () -> Unit,
    onOpen: (id: String) -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenPractice: () -> Unit,
    viewModel: SongsViewModel = hiltViewModel(),
) {
    val rows by viewModel.rows.collectAsStateWithLifecycle()
    val calm by viewModel.calm.collectAsStateWithLifecycle()
    val import by viewModel.import.collectAsStateWithLifecycle()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.open(uri)
    }
    LaunchedEffect(import) {
        import.opened?.let {
            viewModel.importHandled()
            onOpen(it)
        }
        if (import.failed) {
            delay(5_000)
            viewModel.importHandled()
        }
    }
    SongsContent(
        rows,
        onBack,
        onOpen,
        onOpenLibrary,
        // Many file managers do not know the MIDI type, so everything is offered.
        onOpenFile = { pick.launch(arrayOf("audio/midi", "audio/x-midi", "application/octet-stream", "*/*")) },
        onOpenPractice = onOpenPractice,
        onFavorite = viewModel::setFavorite,
        import = import,
        moving = !calm,
    )
}

private enum class Shelf(val label: Int, val holds: (SongRow) -> Boolean) {
    All(R.string.shelf_all, { true }),
    Loved(R.string.shelf_loved, { it.favorite }),
    Recent(R.string.shelf_recent, { it.openedAt > 0 }),
    Favorites(R.string.shelf_favorites, { it.kind == SongKind.Favorites }),
    Classical(R.string.shelf_classical, { it.kind == SongKind.Classical }),
    Ragtime(R.string.shelf_ragtime, { it.kind == SongKind.Ragtime }),
    Easy(R.string.shelf_easy, { it.level <= 2 }),
    Hard(R.string.shelf_hard, { it.level >= 4 }),
}

/** The posters at the top: what most people hope to find. */
private val FEATURED = listOf(
    "clair_de_lune", "ode_to_joy", "katibim", "nocturne_9_2", "bella_ciao", "moonlight_3", "korobeiniki",
    "fantaisie_impromptu", "maple_leaf_rag", "vivaldi_spring",
)

private fun String.plain() = Normalizer.normalize(this, Normalizer.Form.NFD)
    .filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }.lowercase().replace('ı', 'i')

@Composable
internal fun SongsContent(
    rows: List<SongRow>,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onOpenLibrary: () -> Unit,
    onOpenFile: () -> Unit = {},
    onOpenPractice: () -> Unit = {},
    onFavorite: (String, Boolean) -> Unit = { _, _ -> },
    import: ImportState = ImportState(),
    moving: Boolean = false,
) {
    val colors = LocalPerdeColors.current
    val insets = WindowInsets.safeDrawing.asPaddingValues()
    val direction = LocalLayoutDirection.current
    val start = insets.calculateStartPadding(direction) + 16.dp
    val end = insets.calculateEndPadding(direction) + 16.dp
    var shelf by rememberSaveable { mutableStateOf(Shelf.All) }
    var query by rememberSaveable { mutableStateOf("") }
    val wanted = query.trim().plain()
    val found = remember(rows, shelf, wanted) {
        rows.filter { shelf.holds(it) && (wanted.isEmpty() || wanted in it.searchable.plain()) }
            .let { all -> if (shelf == Shelf.Recent) all.sortedByDescending { it.openedAt } else all }
    }
    val posters = remember(rows, shelf, wanted) {
        if (shelf != Shelf.All || wanted.isNotEmpty()) emptyList() else FEATURED.mapNotNull { id -> rows.firstOrNull { it.id == id } }
    }
    val clock = sceneClock(moving)
    Box(Modifier.fillMaxSize().background(colors.lacquer)) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(158.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = start, end = end, bottom = insets.calculateBottomPadding() + 20.dp, top = insets.calculateTopPadding() + 4.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "head", span = { GridItemSpan(maxLineSpan) }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    RailIcon(CoreR.drawable.ic_back, stringResource(R.string.back), onBack)
                    Text(
                        stringResource(R.string.songs_title),
                        style = MaterialTheme.typography.headlineMedium,
                        modifier = Modifier.semantics { heading() },
                    )
                    Search(query, { query = it }, Modifier.weight(1f))
                    if (LocalWindowInfo.current.containerDpSize.width >= 760.dp) {
                        Pill(stringResource(R.string.open_midi), onOpenFile, icon = CoreR.drawable.ic_import, strong = true)
                    } else {
                        RailIcon(CoreR.drawable.ic_import, stringResource(R.string.open_midi), onOpenFile, active = true)
                    }
                    RailIcon(
                        CoreR.drawable.ic_dice,
                        stringResource(R.string.surprise),
                        { found.randomOrNull()?.let { onOpen(it.id) } },
                    )
                    RailIcon(CoreR.drawable.ic_practice, stringResource(R.string.practice_title), onOpenPractice)
                    RailIcon(CoreR.drawable.ic_library, stringResource(R.string.my_music), onOpenLibrary)
                }
            }
            item(key = "shelves", span = { GridItemSpan(maxLineSpan) }) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(Shelf.entries) { s ->
                        TogglePill(stringResource(s.label), s == shelf, { shelf = s })
                    }
                }
            }
            if (posters.isNotEmpty()) {
                item(key = "posters", span = { GridItemSpan(maxLineSpan) }) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        items(posters, key = { it.id }) { row ->
                            Entrance(posters.indexOf(row), moving) { Poster(row, clock, onFavorite) { onOpen(row.id) } }
                        }
                    }
                }
            }
            val rest = found - posters.toSet()
            items(rest, key = { it.id }) { row ->
                Entrance(rest.indexOf(row) % 6, moving, Modifier.animateItem()) { Piece(row, onFavorite) { onOpen(row.id) } }
            }
            if (rows.isNotEmpty() && found.isEmpty()) {
                item(key = "nothing", span = { GridItemSpan(maxLineSpan) }) {
                    Text(
                        stringResource(
                            when {
                                wanted.isNotEmpty() -> R.string.nothing_found
                                shelf == Shelf.Loved -> R.string.nothing_loved
                                else -> R.string.nothing_recent
                            },
                        ),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.textMuted,
                        modifier = Modifier.padding(vertical = 32.dp, horizontal = 8.dp),
                    )
                }
            }
        }
        if (import.busy || import.failed) {
            Row(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(insets)
                    .padding(bottom = 14.dp)
                    .background(colors.panel, RoundedCornerShape(12.dp))
                    .padding(horizontal = 18.dp, vertical = 12.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (import.busy) CircularProgressIndicator(Modifier.size(20.dp), color = colors.accent, strokeWidth = 2.5.dp)
                Text(
                    stringResource(if (import.busy) R.string.opening_file else R.string.not_midi),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
    }
}

/** Cards rise into place one after the other. */
@Composable
private fun Entrance(order: Int, moving: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val rise = remember { Animatable(if (moving) 0f else 1f) }
    LaunchedEffect(Unit) {
        delay(38L * order.coerceIn(0, 8))
        rise.animateTo(1f, spring(0.72f, Spring.StiffnessMediumLow))
    }
    Box(
        modifier.graphicsLayer {
            alpha = rise.value.coerceIn(0f, 1f)
            translationY = (1f - rise.value) * 46.dp.toPx()
            val scale = 0.90f + 0.10f * rise.value
            scaleX = scale
            scaleY = scale
        },
    ) { content() }
}

/**
 * A button that turns into a text field. A field that is always there would be handed the focus as
 * soon as the screen opens on older systems, and cover the songs with the keyboard.
 */
@Composable
private fun Search(query: String, onChange: (String) -> Unit, modifier: Modifier) {
    val colors = LocalPerdeColors.current
    val focus = LocalFocusManager.current
    val label = stringResource(R.string.search)
    var open by rememberSaveable { mutableStateOf(false) }

    @Composable
    fun frame(clickable: Modifier = Modifier, content: @Composable () -> Unit) = Row(
        Modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.panel)
            .then(clickable)
            .padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(CoreR.drawable.ic_search), null, Modifier.size(20.dp), tint = colors.textMuted)
        Box(Modifier.weight(1f).padding(horizontal = 10.dp)) { content() }
        if (open) {
            RailIcon(
                CoreR.drawable.ic_close,
                stringResource(R.string.clear_search),
                {
                    onChange("")
                    open = false
                },
                Modifier.size(34.dp),
            )
        }
    }

    Box(modifier) {
        if (!open) {
            frame(Modifier.clickable(role = Role.Button) { open = true }) {
                Text(label, style = MaterialTheme.typography.bodyLarge, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            val requester = remember { FocusRequester() }
            LaunchedEffect(Unit) { if (query.isEmpty()) requester.requestFocus() }
            frame {
                BasicTextField(
                    value = query,
                    onValueChange = onChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.text),
                    cursorBrush = SolidColor(colors.accent),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(requester).semantics { contentDescription = label },
                )
            }
        }
    }
}

/** A big, moving cover with the title on it. */
@Composable
private fun Poster(row: SongRow, clock: () -> Float, onFavorite: (String, Boolean) -> Unit, onOpen: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val shadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 2f), 12f)
    Box(
        Modifier
            .size(width = 214.dp, height = 158.dp)
            .springy(source)
            .clip(RoundedCornerShape(16.dp))
            .clickable(source, null, onClickLabel = stringResource(R.string.open_song), onClick = onOpen),
    ) {
        CoverArt(row.id, row.motif, Modifier.fillMaxSize(), clock)
        Spacer(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0.30f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.72f)),
            ),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(14.dp)) {
            Text(
                row.title,
                style = TextStyle(fontFamily = TitleFace, fontSize = 21.sp, lineHeight = 24.sp, color = Color.White, shadow = shadow),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                row.composer,
                style = MaterialTheme.typography.labelMedium.copy(color = Color.White, shadow = shadow),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (row.stars > 0) Badge(row.stars, Modifier.align(Alignment.TopEnd))
        Heart(row, onFavorite, Modifier.align(Alignment.TopStart))
    }
}

/** Marks a song as a favourite. Sits on covers of any color, so it brings its own shade. */
@Composable
private fun Heart(row: SongRow, onFavorite: (String, Boolean) -> Unit, modifier: Modifier) {
    val source = remember { MutableInteractionSource() }
    val label = stringResource(R.string.favorite, row.title)
    val pop = remember { Animatable(1f) }
    LaunchedEffect(row.favorite) {
        if (!row.favorite) return@LaunchedEffect
        pop.snapTo(0.6f)
        pop.animateTo(1f, spring(0.32f, Spring.StiffnessMedium))
    }
    Box(
        modifier
            .size(44.dp)
            .toggleable(row.favorite, source, null, role = Role.Checkbox) { onFavorite(row.id, it) }
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(if (row.favorite) CoreR.drawable.ic_heart_full else CoreR.drawable.ic_heart),
            contentDescription = null,
            tint = if (row.favorite) Color(0xFFFF6B81) else Color.White,
            modifier = Modifier
                .graphicsLayer {
                    scaleX = pop.value
                    scaleY = pop.value
                }
                .background(Color.Black.copy(alpha = 0.42f), RoundedCornerShape(50))
                .padding(6.dp)
                .size(17.dp),
        )
    }
}

/** Earned stars, readable on a cover of any color. */
@Composable
private fun Badge(stars: Int, modifier: Modifier) = Stars(
    stars,
    15,
    modifier.padding(8.dp).background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 3.dp),
)

@Composable
private fun Piece(row: SongRow, onFavorite: (String, Boolean) -> Unit, onOpen: () -> Unit) {
    val colors = LocalPerdeColors.current
    val source = remember { MutableInteractionSource() }
    Column(
        Modifier
            .springy(source)
            .clip(RoundedCornerShape(14.dp))
            .clickable(source, null, onClickLabel = stringResource(R.string.open_song), onClick = onOpen),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.55f).clip(RoundedCornerShape(14.dp))) {
            CoverArt(row.id, row.motif, Modifier.fillMaxSize())
            if (row.stars > 0) Badge(row.stars, Modifier.align(Alignment.TopEnd))
            Heart(row, onFavorite, Modifier.align(Alignment.TopStart))
        }
        Text(
            row.title,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp, top = 7.dp),
        )
        Text(
            row.composer,
            style = MaterialTheme.typography.labelMedium,
            color = colors.textMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 2.dp),
        )
        Row(
            Modifier.padding(start = 2.dp, top = 5.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            LevelBars(row.level)
            if (row.seconds > 0) {
                Text(
                    "%d:%02d".format(row.seconds / 60, row.seconds % 60),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.textMuted,
                )
            }
        }
    }
}

/** Difficulty as rising piano keys, one to five. */
@Composable
private fun LevelBars(level: Int, color: Color = LocalPerdeColors.current.accent) {
    val colors = LocalPerdeColors.current
    val description = stringResource(R.string.level_description, level)
    Spacer(
        Modifier
            .size(width = 20.dp, height = 13.dp)
            .semantics { contentDescription = description }
            .drawBehind {
                val step = size.width / 5
                for (i in 0 until 5) {
                    val h = size.height * (0.36f + 0.16f * i)
                    drawRoundRect(
                        if (i < level) color else colors.textMuted.copy(alpha = 0.35f),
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
