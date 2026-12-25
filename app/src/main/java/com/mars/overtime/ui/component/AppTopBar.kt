package com.mars.overtime.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.mars.overtime.ui.theme.AppDimens
import com.mars.overtime.ui.theme.AppIconSize
import com.mars.overtime.ui.theme.AppShapes
import com.mars.overtime.util.rememberBlurEnabled
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全 App 统一顶栏 —— 参考 MIUIX GlassTopAppBar / TopAppBar 的材质与行为。
 *
 * 设计要点（对齐 MIUIX 0.9.5+ GlassTopAppBarDefaults）：
 * - **背景带**：毛玻璃之上叠加一条自顶向下平滑渐隐的渐变带（smootherstep 曲线，
 *   最大不透明度 0.90），渐隐在顶栏内部完成，不产生硬分割线、也不增加布局高度；
 * - **滚动感知**：内容在顶部时降低渐变带强度保持通透，列表滚动后提升至完整强度，
 *   压住从透明顶栏下方穿透的列表文字（此前仅设置页做了 scrim，其余页会「透字」）；
 * - **窗口边距**：背景铺满全宽（含刘海区），前景先避让横向 displayCutout / navigationBars，
 *   再避让顶部 systemBars，与 MIUIX [SmallTopAppBar] 的默认 insets 顺序一致；
 * - **横屏 / 平板限宽**：前景标题与控件限制在 [AppDimens.contentMaxWidth] 内居中，
 *   与下方内容列左右边缘严格对齐，避免横屏下标题飘在最左、按钮飘在最右。
 *
 * 依赖仍为 MIUIX 0.9.4：复用其 [SmallTopAppBar] / [TopAppBar] / [ScrollBehavior]，
 * 不引入 miuix-glass 新坐标，避免破坏现有依赖排除策略。
 *
 * @param title 折叠态 / 紧凑态标题
 * @param backdrop 内容层注册的高斯模糊采样源
 * @param largeTitle 非空且提供 [scrollBehavior] 时启用 MIUIX 大标题折叠模式
 * @param scrollBehavior 由 MiuixScrollBehavior() 创建，并与内容层 nestedScroll 联动
 * @param isContentScrolled 内容是否偏离顶部（通常传 listState.canScrollBackward）
 */
@Composable
fun AppTopBar(
    title: String,
    backdrop: LayerBackdrop,
    modifier: Modifier = Modifier,
    largeTitle: String? = null,
    scrollBehavior: ScrollBehavior? = null,
    isContentScrolled: Boolean = false,
    navigationIcon: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    blurSupported: Boolean = rememberBlurEnabled()
) {
    // 与 GlassTopAppBarDefaults.bandBrush 同构：平滑曲线从 0.90 渐隐到 0，
    // 避免线性渐变在顶栏底边出现明显「色阶」或实色搁板感。
    val surface = MiuixTheme.colorScheme.surface
    val bandBrush = remember(surface) { appTopBarBandBrush(surface) }
    val scrollProgress by animateFloatAsState(
        targetValue = if (isContentScrolled) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "AppTopBarScrollProgress"
    )
    // 顶部未滚动时保留轻微遮罩（配合毛玻璃保证标题可读），滚动后拉满压住穿透内容
    val bandAlpha = 0.22f + 0.78f * scrollProgress

    Box(modifier = modifier.fillMaxWidth()) {
        // 全宽背景层：内容层延伸到顶栏背后作为采样源，背景带横贯屏幕（含横屏刘海区）
        Box(
            Modifier
                .matchParentSize()
                .textureBlur(
                    backdrop = backdrop,
                    shape = AppShapes.radiusZero,
                    blurRadius = 40f,
                    enabled = blurSupported
                )
        )
        if (blurSupported) {
            Box(
                Modifier
                    .matchParentSize()
                    .background(brush = bandBrush, alpha = bandAlpha)
            )
        } else {
            // 设备不支持运行时 shader 时回退到不透明 surface，保证标题始终可读
            Box(Modifier.matchParentSize().background(surface))
        }

        // 前景：先在安全区内避让横向刘海/侧边导航栏，再限宽居中对齐内容列
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
        ) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .widthIn(max = AppDimens.contentMaxWidth)
            ) {
                val barModifier = Modifier.windowInsetsPadding(
                    WindowInsets.systemBars.only(WindowInsetsSides.Top)
                )
                if (largeTitle != null && scrollBehavior != null) {
                    TopAppBar(
                        title = title,
                        largeTitle = largeTitle,
                        scrollBehavior = scrollBehavior,
                        navigationIcon = navigationIcon ?: {},
                        actions = actions,
                        color = Color.Transparent,
                        defaultWindowInsetsPadding = false,
                        titlePadding = AppDimens.pageHorizontal,
                        navigationIconPadding = AppDimens.pageHorizontal,
                        actionIconPadding = AppDimens.pageHorizontal,
                        modifier = barModifier
                    )
                } else {
                    SmallTopAppBar(
                        title = title,
                        navigationIcon = navigationIcon ?: {},
                        actions = actions,
                        color = Color.Transparent,
                        defaultWindowInsetsPadding = false,
                        titlePadding = AppDimens.pageHorizontal,
                        navigationIconPadding = AppDimens.pageHorizontal,
                        actionIconPadding = AppDimens.pageHorizontal,
                        modifier = barModifier
                    )
                }
            }
        }
    }
}

/** MIUIX GlassTopAppBar 同款 smootherstep 渐变带：顶部 0.90 → 底部 0。 */
private fun appTopBarBandBrush(color: Color): Brush {
    val stops = FloatArray(17) { it / 16f }
    val colorStops = stops.map { t ->
        val fade = t * t * t * (t * (t * 6f - 15f) + 10f)
        t to color.copy(alpha = color.alpha * 0.90f * (1f - fade))
    }.toTypedArray()
    return Brush.verticalGradient(*colorStops)
}

/**
 * MIUIX GlassIconButton 风格的顶栏圆形玻璃按钮：
 * 44dp 圆形容器 + 半透明填充 + 边缘高光描边，浅/深色各按 GlassTopAppBarDefaults.buttonFill()
 * 与 buttonStroke() 的口径取值；Surface(onClick) 自带 MIUIX 标准按压反馈。
 */
@Composable
fun AppTopBarIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val fill = if (dark) Color(0xFF2C2C2C) else Color.White
    Surface(
        onClick = onClick,
        shape = AppShapes.pill,
        color = fill.copy(alpha = 0.55f),
        border = BorderStroke(width = 1.dp, color = Color.White.copy(alpha = if (dark) 0.16f else 0.55f)),
        modifier = modifier.size(AppDimens.topBarButtonSize)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.size(AppIconSize.md)
            )
        }
    }
}
