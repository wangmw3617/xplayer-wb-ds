package com.xplayer.app.ui.player

import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed as listItemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xplayer.app.R
import com.xplayer.app.data.datastore.AnimationLevel
import com.xplayer.app.data.datastore.AspectMode
import com.xplayer.app.data.datastore.RotationMode
import com.xplayer.app.data.datastore.SubtitlePrefs
import com.xplayer.app.data.datastore.labelRes
import com.xplayer.app.data.hongguo.HongguoUri
import com.xplayer.app.data.local.HdrType
import com.xplayer.app.data.media.MediaInfo
import com.xplayer.app.data.media.MediaInfoProbe
import com.xplayer.app.data.media.MediaTrackInfo
import com.xplayer.app.data.scanner.SubtitleFinder
import com.xplayer.app.data.source.MediaSource
import com.xplayer.app.data.source.NetworkUrlSource
import com.xplayer.app.data.source.SidecarSubtitle
import com.xplayer.app.player.engine.EngineType
import com.xplayer.app.player.engine.TrackInfo
import com.xplayer.app.ui.components.HdrBadge
import com.xplayer.app.ui.components.MicroBadge
import com.xplayer.app.ui.icons.XPlayerIcons
import com.xplayer.app.ui.theme.LocalAnimationLevel
import com.xplayer.app.ui.theme.scaleDuration
import com.xplayer.app.util.Formatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

internal enum class PlayerSheet {
    TRACKS,
    PLAYLIST,
    SPEED,
    SETTINGS,
    ASPECT,
    SUBTITLE,
    MEDIA_INFO,
}

internal fun PlayerSheet.isSettingsChild(): Boolean =
    this == PlayerSheet.ASPECT || this == PlayerSheet.SUBTITLE || this == PlayerSheet.MEDIA_INFO

/** 字幕样式预设颜色，与设置详情页共享 */
val SUBTITLE_COLOR_PRESETS: List<Pair<Long, Int>> = listOf(
    0xFFFFFFFF to R.string.settings_sub_color_white,
    0xFFFFEB3B to R.string.settings_sub_color_yellow,
    0xFF80DEEA to R.string.settings_sub_color_cyan,
    0xFFB9F6CA to R.string.settings_sub_color_green,
)

@Composable
private fun panelSliderColors() = SliderDefaults.colors(
    thumbColor = Color.White,
    activeTrackColor = MaterialTheme.colorScheme.primary,
    inactiveTrackColor = Color.White.copy(alpha = 0.25f),
)

/**
 * 播放页统一半屏 / 2/5 屏半透明侧边栏容器：
 * 播放设置及其所有二级菜单（画面比例、字幕样式、媒体信息）与音轨、倍速面板
 * 共用同一常驻容器并支持面板内平滑前进与返回，避免跳出全屏或重造遮罩导致的割裂感。
 */
@Composable
internal fun PlayerPanelOverlay(
    sheet: PlayerSheet?,
    onSheetChange: (PlayerSheet?) -> Unit,
    audioTracks: List<TrackInfo>,
    subtitleTracks: List<TrackInfo>,
    selectedAudio: String?,
    selectedSubtitle: String?,
    subtitleDelayMs: Long,
    supportsDelay: Boolean,
    onSelectAudio: (TrackInfo) -> Unit,
    onSelectSubtitle: (TrackInfo?) -> Unit,
    onDelayChange: (Long) -> Unit,
    onImportSubtitle: (SidecarSubtitle) -> Unit,
    onImportFailed: () -> Unit,
    currentSpeed: Float,
    onSpeed: (Float) -> Unit,
    currentAspect: AspectMode,
    onSelectAspect: (AspectMode) -> Unit,
    subtitleStyle: SubtitlePrefs,
    onSubtitleStyleChange: (SubtitlePrefs) -> Unit,
    engine: EngineType,
    mpvAvailable: Boolean,
    mpvBlockedByUri: Boolean,
    rotationMode: RotationMode,
    mediaSource: MediaSource?,
    sourceKind: String,
    sourceKey: String,
    sourceTitle: String,
    onSwitchEngine: (EngineType) -> Unit,
    onScreenshot: () -> Unit,
    onBackgroundAudio: () -> Unit,
    onPip: () -> Unit,
    onRotate: (RotationMode) -> Unit,
    onLock: () -> Unit,
    playlist: List<MediaSource> = emptyList(),
    playlistIndex: Int = 0,
    onSelectPlaylistIndex: (Int) -> Unit = {},
) {
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp > configuration.screenHeightDp
    val animLevel = LocalAnimationLevel.current
    val durationMs = animLevel.scaleDuration(240)

    var lastActiveSheet by remember { mutableStateOf(sheet) }
    if (sheet != null) {
        lastActiveSheet = sheet
    }
    val active = sheet ?: lastActiveSheet

    val panelShape = if (isLandscape) {
        RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
    } else {
        RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    }

    val panelModifier = if (isLandscape) {
        Modifier
            .fillMaxHeight()
            .fillMaxWidth(0.42f)
            .widthIn(min = 300.dp, max = 440.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.50f)
    }

    val settingsScroll = rememberScrollState()

    val panelGlassBrush = remember {
        Brush.verticalGradient(
            0f to Color(0xFF1A202F).copy(alpha = 0.72f),
            0.52f to Color(0xFF111521).copy(alpha = 0.66f),
            1f to Color(0xFF0E121B).copy(alpha = 0.70f),
        )
    }
    val panelSheenBrush = remember {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = 0.14f),
            0.26f to Color.White.copy(alpha = 0.02f),
            1f to Color.Transparent,
        )
    }
    val primaryAccent = MaterialTheme.colorScheme.primary
    val panelBorderBrush = remember(primaryAccent) {
        Brush.linearGradient(
            0f to Color.White.copy(alpha = 0.36f),
            0.5f to Color.White.copy(alpha = 0.12f),
            1f to primaryAccent.copy(alpha = 0.28f),
        )
    }

    AnimatedVisibility(
        visible = sheet != null,
        enter = if (animLevel == AnimationLevel.OFF) EnterTransition.None else fadeIn(tween(durationMs)),
        exit = if (animLevel == AnimationLevel.OFF) ExitTransition.None else fadeOut(tween(durationMs)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.16f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { onSheetChange(null) },
                ),
        ) {
            if (active != null) {
                Box(
                    modifier = panelModifier
                        .align(if (isLandscape) Alignment.CenterEnd else Alignment.BottomCenter)
                        .animateEnterExit(
                            enter = when {
                                animLevel == AnimationLevel.OFF -> EnterTransition.None
                                isLandscape -> slideInHorizontally(tween(durationMs)) { it }
                                else -> slideInVertically(tween(durationMs)) { it }
                            },
                            exit = when {
                                animLevel == AnimationLevel.OFF -> ExitTransition.None
                                isLandscape -> slideOutHorizontally(tween(durationMs)) { it }
                                else -> slideOutVertically(tween(durationMs)) { it }
                            },
                        )
                        .clip(panelShape)
                        .background(panelGlassBrush)
                        .background(panelSheenBrush)
                        .border(1.dp, panelBorderBrush, panelShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {},
                        ),
                ) {
                    CompositionLocalProvider(LocalContentColor provides Color.White) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (isLandscape) {
                                        Modifier
                                            .statusBarsPadding()
                                            .navigationBarsPadding()
                                            .displayCutoutPadding()
                                    } else {
                                        Modifier.navigationBarsPadding()
                                    },
                                )
                                .padding(horizontal = 20.dp, vertical = 14.dp),
                        ) {
                            PanelHeaderBar(
                                title = panelTitle(
                                    sheet = active,
                                    speed = currentSpeed,
                                    playlistIndex = playlistIndex,
                                    playlistSize = playlist.size,
                                ),
                                showBack = active.isSettingsChild(),
                                onBack = { onSheetChange(PlayerSheet.SETTINGS) },
                                onDismiss = { onSheetChange(null) },
                            )
                            Spacer(Modifier.height(10.dp))

                            AnimatedContent(
                                targetState = active,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                transitionSpec = {
                                    if (animLevel == AnimationLevel.OFF) {
                                        EnterTransition.None togetherWith ExitTransition.None
                                    } else {
                                        val enteringChild = initialState == PlayerSheet.SETTINGS && targetState.isSettingsChild()
                                        val returningParent = initialState.isSettingsChild() && targetState == PlayerSheet.SETTINGS
                                        when {
                                            enteringChild -> {
                                                (slideInHorizontally(tween(durationMs)) { it / 3 } + fadeIn(tween(durationMs)))
                                                    .togetherWith(slideOutHorizontally(tween(durationMs)) { -it / 4 } + fadeOut(tween(durationMs / 2)))
                                            }
                                            returningParent -> {
                                                (slideInHorizontally(tween(durationMs)) { -it / 3 } + fadeIn(tween(durationMs)))
                                                    .togetherWith(slideOutHorizontally(tween(durationMs)) { it / 4 } + fadeOut(tween(durationMs / 2)))
                                            }
                                            else -> {
                                                fadeIn(tween(durationMs / 2)) togetherWith fadeOut(tween(durationMs / 2))
                                            }
                                        }
                                    }
                                },
                                label = "playerPanelPage",
                            ) { target ->
                                when (target) {
                                    PlayerSheet.TRACKS -> TracksPanelContent(
                                        audioTracks = audioTracks,
                                        subtitleTracks = subtitleTracks,
                                        selectedAudio = selectedAudio,
                                        selectedSubtitle = selectedSubtitle,
                                        subtitleDelayMs = subtitleDelayMs,
                                        supportsDelay = supportsDelay,
                                        onSelectAudio = onSelectAudio,
                                        onSelectSubtitle = onSelectSubtitle,
                                        onDelayChange = onDelayChange,
                                        onImportSubtitle = onImportSubtitle,
                                        onImportFailed = onImportFailed,
                                    )

                                    PlayerSheet.SPEED -> SpeedPanelContent(
                                        current = currentSpeed,
                                        onSpeed = onSpeed,
                                    )

                                    PlayerSheet.SETTINGS -> PlayerSettingsPanelContent(
                                        scrollState = settingsScroll,
                                        engine = engine,
                                        mpvAvailable = mpvAvailable,
                                        mpvBlockedByUri = mpvBlockedByUri,
                                        aspectLabel = stringResource(currentAspect.labelRes()),
                                        rotationMode = rotationMode,
                                        onSwitchEngine = { targetEngine ->
                                            onSheetChange(null)
                                            onSwitchEngine(targetEngine)
                                        },
                                        onAspect = { onSheetChange(PlayerSheet.ASPECT) },
                                        onSubtitleStyle = { onSheetChange(PlayerSheet.SUBTITLE) },
                                        onMediaInfo = { onSheetChange(PlayerSheet.MEDIA_INFO) },
                                        onScreenshot = onScreenshot,
                                        onBackgroundAudio = onBackgroundAudio,
                                        onPip = onPip,
                                        onRotate = onRotate,
                                        onLock = onLock,
                                    )

                                    PlayerSheet.ASPECT -> AspectPanelContent(
                                        current = currentAspect,
                                        onSelect = onSelectAspect,
                                    )

                                    PlayerSheet.SUBTITLE -> SubtitleStylePanelContent(
                                        style = subtitleStyle,
                                        onChange = onSubtitleStyleChange,
                                    )

                                    PlayerSheet.MEDIA_INFO -> MediaInfoPanelContent(
                                        source = mediaSource,
                                        sourceKind = sourceKind,
                                        sourceKey = sourceKey,
                                        sourceTitle = sourceTitle,
                                    )

                                    PlayerSheet.PLAYLIST -> PlaylistPanelContent(
                                        playlist = playlist,
                                        activeIndex = playlistIndex,
                                        onSelectIndex = { idx ->
                                            onSelectPlaylistIndex(idx)
                                            onSheetChange(null)
                                        },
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

@Composable
private fun panelTitle(
    sheet: PlayerSheet,
    speed: Float,
    playlistIndex: Int,
    playlistSize: Int,
): String = when (sheet) {
    PlayerSheet.TRACKS -> stringResource(R.string.player_tracks)
    PlayerSheet.PLAYLIST -> stringResource(
        R.string.player_playlist_title,
        (playlistIndex + 1).coerceAtLeast(1),
        playlistSize.coerceAtLeast(1),
    )
    PlayerSheet.SPEED -> "${stringResource(R.string.player_speed)} · ${stringResource(R.string.settings_speed_x, Formatters.speed(speed))}"
    PlayerSheet.SETTINGS -> stringResource(R.string.player_settings)
    PlayerSheet.ASPECT -> stringResource(R.string.player_aspect)
    PlayerSheet.SUBTITLE -> stringResource(R.string.player_subtitle_style)
    PlayerSheet.MEDIA_INFO -> stringResource(R.string.info_title)
}

@Composable
private fun PanelHeaderBar(
    title: String,
    showBack: Boolean,
    onBack: () -> Unit,
    onDismiss: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showBack) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.11f))
                    .border(0.6.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.common_back),
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.size(16.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.11f))
                .border(0.6.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(R.string.common_close),
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TracksPanelContent(
    audioTracks: List<TrackInfo>,
    subtitleTracks: List<TrackInfo>,
    selectedAudio: String?,
    selectedSubtitle: String?,
    subtitleDelayMs: Long,
    supportsDelay: Boolean,
    onSelectAudio: (TrackInfo) -> Unit,
    onSelectSubtitle: (TrackInfo?) -> Unit,
    onDelayChange: (Long) -> Unit,
    onImportSubtitle: (SidecarSubtitle) -> Unit,
    onImportFailed: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val imported = withContext(Dispatchers.IO) {
                    SubtitleFinder.importFromUri(context, uri)
                }
                if (imported != null) onImportSubtitle(imported) else onImportFailed()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Text(
            text = stringResource(R.string.player_track_audio),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        if (audioTracks.isEmpty()) {
            Text(
                text = stringResource(R.string.player_no_tracks),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.65f),
                modifier = Modifier.padding(vertical = 8.dp),
            )
        }
        val monoLabel = stringResource(R.string.media_channel_mono)
        val stereoLabel = stringResource(R.string.media_channel_stereo)
        audioTracks.forEach { track ->
            val chLabel = track.channels?.let { ch ->
                when (ch) {
                    1 -> monoLabel
                    2 -> stereoLabel
                    6 -> "5.1"
                    8 -> "7.1"
                    else -> stringResource(R.string.media_channel_count, ch)
                }
            }
            val codec = Formatters.codecLabel(track.mimeType) ?: track.mimeType?.substringAfter('/')?.uppercase(Locale.US)
            PanelSelectableRow(
                title = track.label,
                subtitle = listOfNotNull(
                    track.language?.uppercase(Locale.US),
                    chLabel,
                    codec,
                ).joinToString(" · "),
                selected = track.id == selectedAudio,
                onClick = { onSelectAudio(track) },
            )
        }

        Spacer(Modifier.height(10.dp))
        HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
        Spacer(Modifier.height(10.dp))

        Text(
            text = stringResource(R.string.player_track_subtitle),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        PanelSelectableRow(
            title = stringResource(R.string.player_subtitle_off),
            subtitle = null,
            selected = selectedSubtitle == null,
            onClick = { onSelectSubtitle(null) },
        )
        val extTag = stringResource(R.string.player_track_ext)
        val intTag = stringResource(R.string.player_track_internal)
        subtitleTracks.forEach { track ->
            PanelSelectableRow(
                title = track.label,
                subtitle = listOfNotNull(
                    track.language?.uppercase(Locale.US),
                    if (track.isExternal) extTag else intTag,
                ).joinToString(" · "),
                selected = track.id == selectedSubtitle,
                onClick = { onSelectSubtitle(track) },
            )
        }
        TextButton(onClick = { picker.launch(arrayOf("*/*")) }) {
            Icon(
                imageVector = XPlayerIcons.Subtitles,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = stringResource(R.string.player_import_subtitle),
                color = MaterialTheme.colorScheme.primary,
            )
        }

        Spacer(Modifier.height(8.dp))
        HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
        Spacer(Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.player_subtitle_delay),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = if (supportsDelay) 1f else 0.55f),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.player_delay_value, subtitleDelayMs),
                style = MaterialTheme.typography.labelLarge,
                color = if (supportsDelay) {
                    MaterialTheme.colorScheme.primary
                } else {
                    Color.White.copy(alpha = 0.4f)
                },
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            listOf(-500L, -100L, 100L, 500L).forEach { step ->
                TextButton(
                    enabled = supportsDelay,
                    onClick = { onDelayChange(subtitleDelayMs + step) },
                ) {
                    Text(
                        text = if (step > 0) "+$step" else step.toString(),
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = if (supportsDelay) 0.88f else 0.35f),
                    )
                }
            }
            TextButton(
                enabled = supportsDelay && subtitleDelayMs != 0L,
                onClick = { onDelayChange(0L) },
            ) {
                Text(
                    text = stringResource(R.string.common_zero),
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.primary.copy(
                        alpha = if (supportsDelay && subtitleDelayMs != 0L) 1f else 0.35f,
                    ),
                )
            }
        }
        if (!supportsDelay) {
            Text(
                text = stringResource(R.string.player_delay_unsupported),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.65f),
            )
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun PlaylistPanelContent(
    playlist: List<MediaSource>,
    activeIndex: Int,
    onSelectIndex: (Int) -> Unit,
) {
    val parsedNumbers = remember(playlist) {
        playlist.map { src ->
            val rawKey = (src as? NetworkUrlSource)?.persistentKey ?: src.key
            HongguoUri.parse(rawKey)?.episodeNumber?.takeIf { it > 0 }
        }
    }
    val useEpisodeGrid = remember(parsedNumbers) {
        parsedNumbers.isNotEmpty() && parsedNumbers.count { it != null } >= (parsedNumbers.size + 1) / 2
    }

    if (useEpisodeGrid) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 62.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            gridItemsIndexed(
                items = playlist,
                key = { idx, src -> "${src.key}#$idx" },
            ) { idx, _ ->
                val selected = idx == activeIndex
                val label = parsedNumbers[idx]?.toString() ?: "${idx + 1}"
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (selected) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.88f)
                            } else {
                                Color.White.copy(alpha = 0.10f)
                            },
                        )
                        .border(
                            width = 0.7.dp,
                            color = Color.White.copy(alpha = if (selected) 0.42f else 0.16f),
                            shape = RoundedCornerShape(12.dp),
                        )
                        .clickable { onSelectIndex(idx) }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else Color.White,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            listItemsIndexed(
                items = playlist,
                key = { idx, src -> "${src.key}#$idx" },
            ) { idx, src ->
                val selected = idx == activeIndex
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) Color.White.copy(alpha = 0.10f) else Color.Transparent)
                        .clickable { onSelectIndex(idx) }
                        .padding(horizontal = 10.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${idx + 1}.",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.55f),
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        modifier = Modifier.width(30.dp),
                    )
                    Text(
                        text = src.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (selected) MaterialTheme.colorScheme.primary else Color.White,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (selected) {
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelSelectableRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) Color.White.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.72f),
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) MaterialTheme.colorScheme.primary else Color.White,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.65f),
                )
            }
        }
        if (selected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SpeedPanelContent(current: Float, onSpeed: (Float) -> Unit) {
    var draft by remember(current) { mutableFloatStateOf(current) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Slider(
            value = draft,
            onValueChange = { raw ->
                val quantized = (raw * 20f).roundToInt() / 20f
                if (quantized != draft) {
                    draft = quantized
                }
            },
            onValueChangeFinished = { onSpeed(draft) },
            valueRange = 0.25f..4f,
            colors = panelSliderColors(),
            modifier = Modifier.padding(vertical = 8.dp),
        )
        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f, 3f, 4f).chunked(4).forEach { row ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                row.forEach { preset ->
                    val selected = preset == draft
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.88f)
                                } else {
                                    Color.White.copy(alpha = 0.10f)
                                },
                            )
                            .border(
                                width = 0.6.dp,
                                color = Color.White.copy(alpha = if (selected) 0.34f else 0.16f),
                                shape = RoundedCornerShape(12.dp),
                            )
                            .clickable {
                                draft = preset
                                onSpeed(preset)
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(R.string.settings_speed_x, Formatters.speed(preset)),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else Color.White,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AspectPanelContent(current: AspectMode, onSelect: (AspectMode) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        AspectMode.entries.forEach { mode ->
            PanelSelectableRow(
                title = stringResource(mode.labelRes()),
                icon = XPlayerIcons.AspectRatio,
                selected = mode == current,
                onClick = { onSelect(mode) },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SubtitleStylePanelContent(
    style: SubtitlePrefs,
    onChange: (SubtitlePrefs) -> Unit,
) {
    var draft by remember(style) { mutableStateOf(style) }
    val sliderColors = panelSliderColors()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Text(
            text = "${stringResource(R.string.settings_sub_font_size)} · ${draft.fontScalePercent}%",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.85f),
        )
        Slider(
            value = draft.fontScalePercent.toFloat(),
            onValueChange = { draft = draft.copy(fontScalePercent = it.roundToInt()) },
            onValueChangeFinished = { onChange(draft) },
            valueRange = 50f..220f,
            colors = sliderColors,
        )

        Text(
            text = "${stringResource(R.string.settings_sub_outline)} · ${draft.outlinePercent}%",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.85f),
        )
        Slider(
            value = draft.outlinePercent.toFloat(),
            onValueChange = { draft = draft.copy(outlinePercent = it.roundToInt()) },
            onValueChangeFinished = { onChange(draft) },
            valueRange = 0f..200f,
            colors = sliderColors,
        )

        Text(
            text = stringResource(R.string.settings_sub_color),
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.85f),
        )
        Spacer(Modifier.height(6.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SUBTITLE_COLOR_PRESETS.forEach { (argb, _) ->
                val selected = draft.colorArgb == argb
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color(argb.toInt()))
                        .then(
                            if (selected) {
                                Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                            } else {
                                Modifier
                            },
                        )
                        .clickable {
                            draft = draft.copy(colorArgb = argb)
                            onChange(draft)
                        },
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        PanelSwitchRow(
            label = stringResource(R.string.settings_sub_shadow),
            checked = draft.shadow,
            onCheckedChange = {
                draft = draft.copy(shadow = it)
                onChange(draft)
            },
        )
        PanelSwitchRow(
            label = stringResource(R.string.settings_sub_bg),
            checked = draft.backgroundBar,
            onCheckedChange = {
                draft = draft.copy(backgroundBar = it)
                onChange(draft)
            },
        )
        PanelSwitchRow(
            label = stringResource(R.string.settings_sub_force_ass),
            checked = draft.forceAssOverride,
            onCheckedChange = {
                draft = draft.copy(forceAssOverride = it)
                onChange(draft)
            },
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "${stringResource(R.string.settings_sub_margin)} · ${draft.bottomMarginDp} dp",
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.85f),
        )
        Slider(
            value = draft.bottomMarginDp.toFloat(),
            onValueChange = { draft = draft.copy(bottomMarginDp = it.roundToInt()) },
            onValueChangeFinished = { onChange(draft) },
            valueRange = 0f..120f,
            colors = sliderColors,
        )
    }
}

@Composable
private fun PanelSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = Color.White,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = MaterialTheme.colorScheme.primary,
                uncheckedThumbColor = Color.White.copy(alpha = 0.85f),
                uncheckedTrackColor = Color.White.copy(alpha = 0.22f),
            ),
        )
    }
}

@Composable
private fun PlayerSettingsPanelContent(
    scrollState: ScrollState,
    engine: EngineType,
    mpvAvailable: Boolean,
    mpvBlockedByUri: Boolean,
    aspectLabel: String,
    rotationMode: RotationMode,
    onSwitchEngine: (EngineType) -> Unit,
    onAspect: () -> Unit,
    onSubtitleStyle: () -> Unit,
    onMediaInfo: () -> Unit,
    onScreenshot: () -> Unit,
    onBackgroundAudio: () -> Unit,
    onPip: () -> Unit,
    onRotate: (RotationMode) -> Unit,
    onLock: () -> Unit,
    playlist: List<MediaSource> = emptyList(),
    playlistIndex: Int = 0,
    onSelectPlaylistIndex: (Int) -> Unit = {},
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState),
    ) {
        PlayerSheetSectionTitle(stringResource(R.string.player_settings_engine))
        PlayerEngineRow(
            title = "Media3",
            subtitle = stringResource(R.string.player_engine_media3_desc),
            icon = XPlayerIcons.Video,
            selected = engine == EngineType.MEDIA3,
            enabled = true,
            onClick = { onSwitchEngine(EngineType.MEDIA3) },
        )
        PlayerEngineRow(
            title = "libmpv",
            subtitle = when {
                !mpvAvailable -> stringResource(R.string.player_engine_unavailable)
                mpvBlockedByUri -> stringResource(R.string.player_engine_uri_media3_only)
                else -> stringResource(R.string.player_engine_mpv_desc)
            },
            icon = XPlayerIcons.Memory,
            selected = engine == EngineType.MPV,
            enabled = mpvAvailable && !mpvBlockedByUri,
            onClick = { onSwitchEngine(EngineType.MPV) },
        )
        Text(
            text = stringResource(R.string.player_engine_switch_hint),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.56f),
            modifier = Modifier.padding(start = 6.dp, bottom = 6.dp),
        )

        PlayerSheetSectionTitle(stringResource(R.string.player_section_picture))
        PlayerSheetRow(
            icon = XPlayerIcons.AspectRatio,
            title = stringResource(R.string.player_aspect),
            subtitle = aspectLabel,
            onClick = onAspect,
        )
        PlayerSheetRow(
            icon = XPlayerIcons.Subtitles,
            title = stringResource(R.string.player_subtitle_style),
            onClick = onSubtitleStyle,
        )
        PlayerSheetRow(
            icon = Icons.Default.Info,
            title = stringResource(R.string.action_media_info),
            onClick = onMediaInfo,
        )
        Spacer(Modifier.height(4.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.06f))
                .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                .padding(horizontal = 10.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = XPlayerIcons.RotateScreen,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.78f),
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.player_orientation),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stringResource(rotationMode.labelRes()),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                RotationMode.entries.forEach { mode ->
                    val selected = rotationMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.88f)
                                } else {
                                    Color.White.copy(alpha = 0.10f)
                                },
                            )
                            .border(
                                width = 0.6.dp,
                                color = Color.White.copy(alpha = if (selected) 0.34f else 0.16f),
                                shape = RoundedCornerShape(10.dp),
                            )
                            .clickable { onRotate(mode) }
                            .padding(vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(mode.labelRes()),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                Color.White.copy(alpha = 0.88f)
                            },
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }

        PlayerSheetSectionTitle(stringResource(R.string.player_section_actions))
        PlayerSheetRow(
            icon = XPlayerIcons.Camera,
            title = stringResource(R.string.player_screenshot),
            onClick = onScreenshot,
        )
        PlayerSheetRow(
            icon = XPlayerIcons.Headphones,
            title = stringResource(R.string.player_background_audio),
            onClick = onBackgroundAudio,
        )
        PlayerSheetRow(
            icon = XPlayerIcons.PictureInPicture,
            title = stringResource(R.string.player_pip),
            onClick = onPip,
        )
        PlayerSheetRow(
            icon = Icons.Default.Lock,
            title = stringResource(R.string.player_lock),
            onClick = onLock,
        )
        Spacer(Modifier.height(10.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MediaInfoPanelContent(
    source: MediaSource?,
    sourceKind: String,
    sourceKey: String,
    sourceTitle: String,
) {
    val context = LocalContext.current
    var retryTick by remember { mutableIntStateOf(0) }
    val resolvedKey = source?.key ?: sourceKey
    var info by remember(resolvedKey, retryTick) { mutableStateOf<MediaInfo?>(null) }
    var failed by remember(resolvedKey, retryTick) { mutableStateOf(false) }

    LaunchedEffect(source, sourceKind, sourceKey, sourceTitle, retryTick) {
        failed = false
        val result = withContext(Dispatchers.IO) {
            val resolved = source ?: MediaInfoProbe.buildSource(context, sourceKind, sourceKey, sourceTitle)
            runCatching { MediaInfoProbe.probe(context, resolved) }.getOrNull()
        }
        if (result == null) failed = true else info = result
    }

    val current = info
    when {
        failed -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.info_failed),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f),
                )
                Spacer(Modifier.height(12.dp))
                Button(onClick = { retryTick++ }) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.common_retry))
                }
            }
        }

        current == null -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.dp)
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.info_loading),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f),
                )
            }
        }

        else -> Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
        ) {
            Text(
                text = current.displayName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            Spacer(Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                current.container?.let { MicroBadge(it, MaterialTheme.colorScheme.primary) }
                current.videoTracks.firstOrNull()?.let { track ->
                    val label = Formatters.resolutionLabel(track.width ?: 0, track.height ?: 0)
                    if (label.isNotEmpty()) MicroBadge(label, MaterialTheme.colorScheme.primary.copy(alpha = 0.85f))
                }
                HdrBadge(current.hdr)
                current.videoTracks.firstOrNull()?.codec?.let { codec ->
                    MicroBadge(codec, MaterialTheme.colorScheme.secondary.copy(alpha = 0.9f))
                }
            }

            PlayerSheetSectionTitle(stringResource(R.string.info_group_file))
            PanelInfoGroup(
                buildList {
                    add(stringResource(R.string.info_file_name) to current.displayName)
                    add(
                        stringResource(R.string.info_file_location) to
                            if (current.isContentUri) runCatching { Uri.decode(current.location) }.getOrDefault(current.location) else current.location,
                    )
                    if (current.sizeBytes > 0) {
                        add(stringResource(R.string.info_file_size) to Formatters.size(current.sizeBytes))
                    }
                    if (current.modifiedAt > 0) {
                        add(stringResource(R.string.info_file_modified) to Formatters.dateTime(current.modifiedAt))
                    }
                },
            )

            PlayerSheetSectionTitle(stringResource(R.string.info_group_container))
            PanelInfoGroup(
                buildList {
                    add(stringResource(R.string.info_container) to (current.container ?: "-"))
                    add(stringResource(R.string.info_duration) to Formatters.duration(current.durationMs))
                    if (current.overallBitrate > 0) {
                        add(stringResource(R.string.info_bitrate) to Formatters.bitrate(current.overallBitrate))
                    }
                    add(stringResource(R.string.info_track_count) to "${current.tracks.size}")
                },
            )

            if (current.tracks.isEmpty()) {
                Text(
                    text = stringResource(R.string.info_empty_tracks),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                )
            }

            current.videoTracks.forEachIndexed { idx, track ->
                PlayerSheetSectionTitle(
                    stringResource(R.string.info_group_video) + " " + (track.title ?: "#${idx + 1}"),
                )
                PanelInfoGroup(panelVideoRows(track))
            }

            current.audioTracks.forEachIndexed { idx, track ->
                val suffix = (track.title ?: "#${idx + 1}") +
                    (track.language?.let { " · ${it.uppercase(Locale.US)}" } ?: "")
                PlayerSheetSectionTitle(stringResource(R.string.info_group_audio) + " " + suffix)
                PanelInfoGroup(panelAudioRows(track))
            }

            current.subtitleTracks.forEachIndexed { idx, track ->
                val suffix = (track.title ?: "#${idx + 1}") +
                    (track.language?.let { " · ${it.uppercase(Locale.US)}" } ?: "")
                PlayerSheetSectionTitle(stringResource(R.string.info_group_subtitle) + " " + suffix)
                PanelInfoGroup(panelSubtitleRows(track))
            }

            if (current.sidecarSubtitles.isNotEmpty()) {
                PlayerSheetSectionTitle(stringResource(R.string.info_group_sidecar))
                PanelInfoGroup(
                    current.sidecarSubtitles.map { sub ->
                        sub.name to File(sub.path).parentFile?.name.orEmpty()
                    },
                )
            }

            val lowerLoc = current.location.lowercase(Locale.US)
            if (current.tracks.isEmpty() &&
                (lowerLoc.startsWith("http://") || lowerLoc.startsWith("https://") ||
                    lowerLoc.startsWith("rtsp://") || lowerLoc.startsWith("rtmp://"))
            ) {
                Text(
                    text = stringResource(R.string.info_network_note),
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun PanelInfoGroup(rows: List<Pair<String, String>>) {
    if (rows.isEmpty()) return
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.06f))
            .padding(horizontal = 12.dp, vertical = 4.dp),
    ) {
        rows.forEachIndexed { idx, (label, value) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 7.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.65f),
                    modifier = Modifier.widthIn(min = 64.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
            if (idx < rows.lastIndex) {
                HorizontalDivider(color = Color.White.copy(alpha = 0.10f), thickness = 0.5.dp)
            }
        }
    }
}

@Composable
private fun panelVideoRows(track: MediaTrackInfo): List<Pair<String, String>> = buildList {
    if (track.isDefault) add(stringResource(R.string.info_default) to "✓")
    track.codec?.let { add(stringResource(R.string.info_codec) to it) }
    listOfNotNull(track.profile, track.level).joinToString(" ").takeIf { it.isNotBlank() }?.let {
        add(stringResource(R.string.info_profile) to it)
    }
    track.codecString?.takeIf { it.isNotBlank() }?.let { add(stringResource(R.string.info_codec_string) to it) }
    val w = track.width
    val h = track.height
    if (w != null && h != null) {
        val short = Formatters.resolutionLabel(w, h)
        add(stringResource(R.string.info_resolution) to if (short.isNotEmpty()) "$w×$h · $short" else "$w×$h")
    }
    track.frameRate?.takeIf { it > 0f }?.let { add(stringResource(R.string.info_frame_rate) to Formatters.frameRate(it)) }
    track.bitrate?.takeIf { it > 0L }?.let { add(stringResource(R.string.info_bitrate) to Formatters.bitrate(it)) }
    val rangeLabel = when (track.colorRange) {
        "Limited" -> stringResource(R.string.media_color_limited)
        "Full" -> stringResource(R.string.media_color_full)
        else -> track.colorRange
    }
    listOfNotNull(track.colorStandard, track.colorTransfer, rangeLabel)
        .joinToString(" · ")
        .takeIf { it.isNotBlank() }
        ?.let { add(stringResource(R.string.info_color) to it) }
    if (track.hdr != HdrType.NONE) {
        add(stringResource(R.string.info_hdr) to Formatters.hdrLabel(track.hdr))
    }
    track.rotation?.let { add(stringResource(R.string.info_rotation) to "$it°") }
}

@Composable
private fun panelAudioRows(track: MediaTrackInfo): List<Pair<String, String>> = buildList {
    if (track.isDefault) add(stringResource(R.string.info_default) to "✓")
    track.codec?.let { add(stringResource(R.string.info_codec) to it) }
    track.profile?.takeIf { it.isNotBlank() }?.let { add(stringResource(R.string.info_profile) to it) }
    track.channels?.let { ch ->
        val label = when (ch) {
            1 -> stringResource(R.string.media_channel_mono)
            2 -> stringResource(R.string.media_channel_stereo)
            3 -> "2.1"
            6 -> "5.1"
            8 -> "7.1"
            else -> stringResource(R.string.media_channel_count, ch)
        }
        add(stringResource(R.string.info_channels) to label)
    }
    track.sampleRate?.takeIf { it > 0 }?.let { add(stringResource(R.string.info_sample_rate) to Formatters.sampleRateLabel(it)) }
    track.bitrate?.takeIf { it > 0L }?.let { add(stringResource(R.string.info_bitrate) to Formatters.bitrate(it)) }
    track.language?.takeIf { it.isNotBlank() }?.let { add(stringResource(R.string.info_language) to it.uppercase(Locale.US)) }
    track.title?.takeIf { it.isNotBlank() }?.let { add(stringResource(R.string.info_track_title) to it) }
}

@Composable
private fun panelSubtitleRows(track: MediaTrackInfo): List<Pair<String, String>> = buildList {
    if (track.isDefault) add(stringResource(R.string.info_default) to "✓")
    track.codec?.let { add(stringResource(R.string.info_codec) to it) }
    track.language?.takeIf { it.isNotBlank() }?.let { add(stringResource(R.string.info_language) to it.uppercase(Locale.US)) }
    track.title?.takeIf { it.isNotBlank() }?.let { add(stringResource(R.string.info_track_title) to it) }
}

@Composable
private fun PlayerSheetSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 6.dp, top = 12.dp, bottom = 4.dp),
    )
}

@Composable
private fun PlayerEngineRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) Color.White.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(enabled = enabled && !selected, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                Color.White.copy(alpha = if (enabled) 0.78f else 0.35f)
            },
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = when {
                    selected -> MaterialTheme.colorScheme.primary
                    enabled -> Color.White
                    else -> Color.White.copy(alpha = 0.4f)
                },
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = if (enabled) 0.65f else 0.35f),
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onPrimary),
                )
            }
        }
    }
}

@Composable
private fun PlayerSheetRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = Color.White.copy(alpha = 0.78f),
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.65f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (trailing != null) {
            Spacer(Modifier.width(8.dp))
            trailing()
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.52f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
