package com.xplayer.app.ui.hongguo

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
fun rememberHongguoSkeletonColor(): Color {
    val transition = rememberInfiniteTransition(label = "hongguoSkeletonPulse")
    val alpha by transition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.16f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "skeletonAlpha",
    )
    return MaterialTheme.colorScheme.onSurface.copy(alpha = alpha)
}

@Composable
fun HongguoSkeletonBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
    color: Color = rememberHongguoSkeletonColor(),
) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(color),
    )
}

/** 对应 HongguoPosterCard 的 3:4 灰色占位卡片，加载前预先锁定高度，避免内容回来时布局跳动 */
@Composable
fun HongguoPosterCardSkeleton(
    modifier: Modifier = Modifier,
    cardWidth: Dp? = null,
    skeletonColor: Color = rememberHongguoSkeletonColor(),
) {
    val widthMod = if (cardWidth != null) Modifier.width(cardWidth) else Modifier.fillMaxWidth()
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = modifier.then(widthMod),
    ) {
        Column {
            HongguoSkeletonBox(
                shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                color = skeletonColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(76.dp)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                HongguoSkeletonBox(
                    color = skeletonColor,
                    modifier = Modifier
                        .fillMaxWidth(0.86f)
                        .height(13.dp),
                )
                HongguoSkeletonBox(
                    color = skeletonColor,
                    modifier = Modifier
                        .fillMaxWidth(0.62f)
                        .height(13.dp),
                )
                Spacer(Modifier.weight(1f))
                HongguoSkeletonBox(
                    color = skeletonColor,
                    modifier = Modifier
                        .fillMaxWidth(0.48f)
                        .height(11.dp),
                )
            }
        }
    }
}

@Composable
fun HomeDramaRowSkeleton(count: Int = 5) {
    val color = rememberHongguoSkeletonColor()
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        userScrollEnabled = false,
    ) {
        items(count, key = { "home_drama_sk:$it" }) {
            HongguoPosterCardSkeleton(
                cardWidth = 128.dp,
                skeletonColor = color,
            )
        }
    }
}

@Composable
fun SeriesPosterGridSkeleton(
    modifier: Modifier = Modifier.fillMaxSize(),
    columns: GridCells = GridCells.Adaptive(minSize = 108.dp),
    count: Int = 12,
    contentPadding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
    verticalSpacing: Dp = 12.dp,
    includeNavSpacer: Boolean = true,
) {
    val color = rememberHongguoSkeletonColor()
    LazyVerticalGrid(
        columns = columns,
        modifier = modifier,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(verticalSpacing),
        userScrollEnabled = false,
    ) {
        items(count, key = { "poster_grid_sk:$it" }) {
            HongguoPosterCardSkeleton(skeletonColor = color)
        }
        if (includeNavSpacer) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Spacer(Modifier.navigationBarsPadding())
            }
        }
    }
}

@Composable
fun FilterChipRowSkeleton(
    count: Int = 5,
    verticalPadding: Dp = 4.dp,
    startPadding: Dp = 16.dp,
    spacing: Dp = 8.dp,
    color: Color = rememberHongguoSkeletonColor(),
) {
    LazyRow(
        contentPadding = PaddingValues(start = startPadding, end = 16.dp, top = verticalPadding, bottom = verticalPadding),
        horizontalArrangement = Arrangement.spacedBy(spacing),
        userScrollEnabled = false,
    ) {
        items(count, key = { "chip_sk:$it" }) { index ->
            val chipWidth = when (index % 3) {
                0 -> 64.dp
                1 -> 78.dp
                else -> 58.dp
            }
            // Material3 FilterChip 默认拥有 48.dp 最小交互高度，占位行保持同高避免加载完列表整体下移
            Box(
                modifier = Modifier.height(48.dp),
                contentAlignment = Alignment.Center,
            ) {
                HongguoSkeletonBox(
                    shape = RoundedCornerShape(8.dp),
                    color = color,
                    modifier = Modifier
                        .width(chipWidth)
                        .height(32.dp),
                )
            }
        }
    }
}

@Composable
fun FilterPanelSkeleton(rowCount: Int = 3) {
    val color = rememberHongguoSkeletonColor()
    Column(modifier = Modifier.padding(top = 4.dp, bottom = 4.dp)) {
        repeat(rowCount) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HongguoSkeletonBox(
                    color = color,
                    modifier = Modifier
                        .padding(start = 16.dp, end = 6.dp)
                        .width(34.dp)
                        .height(14.dp),
                )
                FilterChipRowSkeleton(
                    count = 5,
                    verticalPadding = 0.dp,
                    startPadding = 0.dp,
                    spacing = 6.dp,
                    color = color,
                )
            }
        }
    }
}

@Composable
fun RankListSkeleton(count: Int = 8) {
    val color = rememberHongguoSkeletonColor()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        userScrollEnabled = false,
    ) {
        items(count, key = { "rank_sk:$it" }) {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.width(34.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        HongguoSkeletonBox(
                            color = color,
                            modifier = Modifier
                                .width(18.dp)
                                .height(18.dp),
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    HongguoSkeletonBox(
                        shape = RoundedCornerShape(14.dp),
                        color = color,
                        modifier = Modifier
                            .width(62.dp)
                            .aspectRatio(3f / 4f),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        HongguoSkeletonBox(
                            color = color,
                            modifier = Modifier
                                .fillMaxWidth(0.72f)
                                .height(16.dp),
                        )
                        HongguoSkeletonBox(
                            color = color,
                            modifier = Modifier
                                .fillMaxWidth(0.46f)
                                .height(12.dp),
                        )
                        HongguoSkeletonBox(
                            color = color,
                            modifier = Modifier
                                .fillMaxWidth(0.88f)
                                .height(12.dp),
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.navigationBarsPadding()) }
    }
}

@Composable
fun NewReleaseListSkeleton(count: Int = 6) {
    val color = rememberHongguoSkeletonColor()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        userScrollEnabled = false,
    ) {
        items(count, key = { "release_sk:$it" }) {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    HongguoSkeletonBox(
                        shape = RoundedCornerShape(14.dp),
                        color = color,
                        modifier = Modifier
                            .width(74.dp)
                            .aspectRatio(3f / 4f),
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            HongguoSkeletonBox(
                                color = color,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(16.dp),
                            )
                            HongguoSkeletonBox(
                                shape = RoundedCornerShape(6.dp),
                                color = color,
                                modifier = Modifier
                                    .width(42.dp)
                                    .height(18.dp),
                            )
                        }
                        HongguoSkeletonBox(
                            color = color,
                            modifier = Modifier
                                .fillMaxWidth(0.55f)
                                .height(12.dp),
                        )
                        HongguoSkeletonBox(
                            color = color,
                            modifier = Modifier
                                .fillMaxWidth(0.42f)
                                .height(12.dp),
                        )
                        HongguoSkeletonBox(
                            color = color,
                            modifier = Modifier
                                .fillMaxWidth(0.92f)
                                .height(12.dp),
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.navigationBarsPadding()) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HotSearchDashboardSkeleton() {
    val color = rememberHongguoSkeletonColor()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        userScrollEnabled = false,
    ) {
        item(key = "hot_guesses_sk") {
            HongguoSkeletonBox(
                color = color,
                modifier = Modifier
                    .padding(horizontal = 4.dp, vertical = 4.dp)
                    .width(88.dp)
                    .height(16.dp),
            )
            Spacer(Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(84.dp, 106.dp, 72.dp, 96.dp, 88.dp, 114.dp, 76.dp, 92.dp).forEach { w ->
                    HongguoSkeletonBox(
                        shape = RoundedCornerShape(14.dp),
                        color = color,
                        modifier = Modifier
                            .width(w)
                            .height(34.dp),
                    )
                }
            }
        }

        items(2, key = { "hot_board_sk:$it" }) {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    HongguoSkeletonBox(
                        color = color,
                        modifier = Modifier
                            .width(108.dp)
                            .height(18.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    repeat(6) { idx ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            HongguoSkeletonBox(
                                color = color,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            HongguoSkeletonBox(
                                color = color,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(14.dp),
                            )
                            Spacer(Modifier.width(16.dp))
                            HongguoSkeletonBox(
                                color = color,
                                modifier = Modifier
                                    .width(if (idx % 2 == 0) 46.dp else 38.dp)
                                    .height(12.dp),
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.navigationBarsPadding()) }
    }
}

@Composable
fun PersonHeaderSkeleton() {
    val color = rememberHongguoSkeletonColor()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HongguoSkeletonBox(
                shape = CircleShape,
                color = color,
                modifier = Modifier.size(60.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                HongguoSkeletonBox(
                    color = color,
                    modifier = Modifier
                        .fillMaxWidth(0.45f)
                        .height(18.dp),
                )
                HongguoSkeletonBox(
                    color = color,
                    modifier = Modifier
                        .fillMaxWidth(0.58f)
                        .height(12.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HongguoSkeletonBox(
                        shape = RoundedCornerShape(6.dp),
                        color = color,
                        modifier = Modifier
                            .width(48.dp)
                            .height(18.dp),
                    )
                    HongguoSkeletonBox(
                        shape = RoundedCornerShape(6.dp),
                        color = color,
                        modifier = Modifier
                            .width(56.dp)
                            .height(18.dp),
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        HongguoSkeletonBox(
            color = color,
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .height(12.dp),
        )
        Spacer(Modifier.height(6.dp))
        HongguoSkeletonBox(
            color = color,
            modifier = Modifier
                .fillMaxWidth(0.68f)
                .height(12.dp),
        )
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
        Spacer(Modifier.height(10.dp))
    }
}
