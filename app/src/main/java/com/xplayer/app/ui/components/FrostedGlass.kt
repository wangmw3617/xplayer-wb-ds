package com.xplayer.app.ui.components

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 磨砂玻璃背景采集状态：在底层滚动容器上通过 [frostedBackdropSource] 录制帧内容，
 * 供上层悬浮控件实时采样并做背景模糊。
 */
@Stable
class FrostedBackdropState internal constructor(
    internal val layer: GraphicsLayer,
) {
    internal var sourceOriginInRoot by mutableStateOf(Offset.Zero)

    @Volatile
    internal var isRecording: Boolean = false
}

/** 全局底栏等跨页悬浮控件共享的背景采样源 */
val LocalAppBackdropState = staticCompositionLocalOf<FrostedBackdropState?> { null }

@Composable
fun rememberFrostedBackdropState(): FrostedBackdropState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { FrostedBackdropState(layer) }
}

/** 底部弹窗统一磨砂底色与遮罩 */
@Composable
fun frostedSheetContainerColor(): Color =
    MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.92f)

fun frostedSheetScrimColor(): Color = Color.Black.copy(alpha = 0.28f)

/**
 * 标记为磨砂玻璃的背景采样源；Android 12+ 才会录制离屏图层，低版本保持零开销直通。
 */
fun Modifier.frostedBackdropSource(
    state: FrostedBackdropState,
    enabled: Boolean = true,
): Modifier =
    if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        this
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                if (state.sourceOriginInRoot != pos) {
                    state.sourceOriginInRoot = pos
                }
            }
            .drawWithContent {
                if (state.isRecording) {
                    drawContent()
                    return@drawWithContent
                }
                state.isRecording = true
                try {
                    state.layer.record {
                        this@drawWithContent.drawContent()
                    }
                } finally {
                    state.isRecording = false
                }
                drawLayer(state.layer)
            }
    } else {
        this
    }

/**
 * 圆形 / 全圆角实时采样磨砂液态玻璃容器：
 * - Android 12+（API 31+）对底层采样图层做外扩防黑边高斯模糊，再叠加半透高光膜与光学折射描边；
 * - Android 10–11 自动回退为通透半透玻璃材质 + 顶部高光描边。
 */
@Composable
fun FrostedGlassSurface(
    backdropState: FrostedBackdropState,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    onClick: (() -> Unit)? = null,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val blurSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val backdropColor = MaterialTheme.colorScheme.background
    val surfaceHigh = MaterialTheme.colorScheme.surfaceContainerHigh
    val surfaceHighest = MaterialTheme.colorScheme.surfaceContainerHighest
    val outlineVariant = MaterialTheme.colorScheme.outlineVariant

    val fillBrush = remember(isDark, blurSupported, surfaceHigh, surfaceHighest) {
        if (isDark) {
            Brush.verticalGradient(
                0f to surfaceHighest.copy(alpha = if (blurSupported) 0.54f else 0.84f),
                0.45f to surfaceHigh.copy(alpha = if (blurSupported) 0.36f else 0.74f),
                1f to surfaceHigh.copy(alpha = if (blurSupported) 0.44f else 0.78f),
            )
        } else {
            Brush.verticalGradient(
                0f to Color.White.copy(alpha = if (blurSupported) 0.74f else 0.90f),
                0.5f to surfaceHigh.copy(alpha = if (blurSupported) 0.46f else 0.78f),
                1f to Color.White.copy(alpha = if (blurSupported) 0.56f else 0.82f),
            )
        }
    }

    val sheenBrush = remember(isDark) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = if (isDark) 0.16f else 0.38f),
            0.38f to Color.White.copy(alpha = 0.02f),
            1f to Color.Transparent,
        )
    }

    val borderBrush = remember(isDark, outlineVariant) {
        if (isDark) {
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.42f),
                0.48f to Color.White.copy(alpha = 0.14f),
                1f to Color.White.copy(alpha = 0.22f),
            )
        } else {
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.95f),
                0.5f to outlineVariant.copy(alpha = 0.32f),
                1f to Color.White.copy(alpha = 0.65f),
            )
        }
    }

    var originInRoot by remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current
    val blurRadiusPx = remember(density) { with(density) { 22.dp.toPx() } }
    val bleedPx = remember(density) { with(density) { 24.dp.roundToPx() } }
    val blurEffect = remember(blurRadiusPx, blurSupported) {
        if (blurSupported) BlurEffect(blurRadiusPx, blurRadiusPx, TileMode.Clamp) else null
    }

    Box(
        modifier = modifier
            .onGloballyPositioned { coords ->
                val pos = coords.positionInRoot()
                if (originInRoot != pos) originInRoot = pos
            }
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = contentAlignment,
    ) {
        if (blurSupported) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .layout { measurable, constraints ->
                        val w = if (constraints.hasBoundedWidth) constraints.maxWidth else 0
                        val h = if (constraints.hasBoundedHeight) constraints.maxHeight else 0
                        // 先外扩采样区域再由父级 clip 裁回目标形状，避免高斯模糊在边缘产生暗角
                        val expandedW = (w + bleedPx * 2).coerceAtLeast(0)
                        val expandedH = (h + bleedPx * 2).coerceAtLeast(0)
                        val placeable = measurable.measure(Constraints.fixed(expandedW, expandedH))
                        layout(w, h) {
                            placeable.placeRelative(-bleedPx, -bleedPx)
                        }
                    }
                    .graphicsLayer {
                        clip = true
                        renderEffect = blurEffect
                    }
                    .drawBehind {
                        drawRect(backdropColor)
                        if (!backdropState.isRecording &&
                            backdropState.layer.size.width > 0 &&
                            backdropState.layer.size.height > 0
                        ) {
                            val offset = originInRoot - backdropState.sourceOriginInRoot
                            translate(
                                left = -offset.x + bleedPx,
                                top = -offset.y + bleedPx,
                            ) {
                                drawLayer(backdropState.layer)
                            }
                        }
                    },
            )
        }

        Box(
            modifier = Modifier
                .matchParentSize()
                .background(fillBrush)
                .background(sheenBrush)
                .border(width = 1.dp, brush = borderBrush, shape = shape),
        )

        content()
    }
}

/**
 * 光学液态玻璃浮层容器：
 * 适用于视频 SurfaceView 之上、手势 HUD、悬浮徽章及无法采集离屏图层的半透明控件。
 * 通过多层冷调渐变底色、顶部液态高光反射及斜向折射高光描边呈现通透玻璃质感。
 */
@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    tintColor: Color = Color(0xFF131824),
    surfaceAlpha: Float = 0.44f,
    accentGlow: Color? = null,
    accentAlpha: Float = 0.28f,
    highlightAlpha: Float = 0.24f,
    borderAlpha: Float = 0.36f,
    borderWidth: Dp = 1.dp,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable BoxScope.() -> Unit,
) {
    val bodyBrush = remember(tintColor, surfaceAlpha) {
        Brush.verticalGradient(
            0f to tintColor.copy(alpha = (surfaceAlpha + 0.08f).coerceIn(0f, 1f)),
            0.55f to tintColor.copy(alpha = surfaceAlpha.coerceIn(0f, 1f)),
            1f to tintColor.copy(alpha = (surfaceAlpha + 0.04f).coerceIn(0f, 1f)),
        )
    }

    val specularBrush = remember(highlightAlpha) {
        Brush.verticalGradient(
            0f to Color.White.copy(alpha = highlightAlpha),
            0.35f to Color.White.copy(alpha = highlightAlpha * 0.14f),
            0.78f to Color.Transparent,
            1f to Color.White.copy(alpha = highlightAlpha * 0.26f),
        )
    }

    val rimBrush = remember(borderAlpha, accentGlow) {
        val tailColor = accentGlow ?: Color.White
        Brush.linearGradient(
            0f to Color.White.copy(alpha = (borderAlpha + 0.22f).coerceIn(0f, 1f)),
            0.48f to Color.White.copy(alpha = (borderAlpha * 0.36f).coerceIn(0f, 1f)),
            1f to tailColor.copy(alpha = (borderAlpha * 0.92f).coerceIn(0f, 1f)),
        )
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(bodyBrush)
            .drawBehind {
                if (accentGlow != null && accentAlpha > 0f && size.minDimension > 0f) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentGlow.copy(alpha = accentAlpha),
                                accentGlow.copy(alpha = accentAlpha * 0.32f),
                                Color.Transparent,
                            ),
                            center = center,
                            radius = size.maxDimension * 0.68f,
                        ),
                    )
                }
            }
            .background(specularBrush)
            .border(width = borderWidth, brush = rimBrush, shape = shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(enabled = enabled, onClick = onClick)
                } else {
                    Modifier
                },
            ),
        contentAlignment = contentAlignment,
        content = content,
    )
}

/** 悬浮顶栏后的柔和渐变遮罩，保留状态栏可读性的同时让滚动内容能透出磨砂玻璃质感 */
@Composable
fun FrostedHeaderScrim(modifier: Modifier = Modifier) {
    val background = MaterialTheme.colorScheme.background
    Box(
        modifier = modifier.background(
            Brush.verticalGradient(
                0f to background.copy(alpha = 0.78f),
                0.50f to background.copy(alpha = 0.36f),
                1f to Color.Transparent,
            ),
        ),
    )
}
