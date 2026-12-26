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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.mars.overtime.ui.theme.AppDimens
import com.mars.overtime.ui.theme.AppIconSize
import com.mars.overtime.ui.theme.AppShapes
import com.mars.overtime.util.rememberBlurEnabled
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Snackbar
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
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

/**
 * 顶栏滚动感知观察器：把任意子列表的嵌套滚动转换成「内容是否离开顶部」布尔值，
 * 供 [AppTopBar] 增强渐变背景带，压住滚动后从透明顶栏下方穿透的列表文字。
 *
 * 与 MiuixScrollBehavior 的区别：本观察器**只读取** consumed 位移、不消费任何滚动，
 * 因此可用于不启用大标题折叠的二级设置页 / 统计页 / 增改页，不会干扰其列表滚动；
 * 主界面仍使用 MiuixScrollBehavior 驱动大标题折叠。
 */
@Stable
class AppTopBarScrollObserver {
    private var accumulated = 0f
    var isScrolled by mutableStateOf(false)
        private set

    /** 切换页面 / tab 时复位滚动累计值，避免上一个列表的滚动状态带到新页面 */
    fun reset() {
        accumulated = 0f
        isScrolled = false
    }

    val nestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource
        ): Offset {
            accumulated += consumed.y
            val scrolled = accumulated < -SCROLL_THRESHOLD_PX
            if (scrolled != isScrolled) isScrolled = scrolled
            return Offset.Zero
        }

        override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
            return Velocity.Zero
        }
    }

    private companion object {
        const val SCROLL_THRESHOLD_PX = 8f
    }
}

@Composable
fun rememberAppTopBarScrollObserver(): AppTopBarScrollObserver = remember {
    AppTopBarScrollObserver()
}

/**
 * 统一的「低高度窗口」判定：横屏手机 / 分屏小窗使用紧凑小标题顶栏，
 * 与主页、设置子页、统计详情页、增改记录页保持完全一致的口径。
 */
@Composable
fun isCompactHeightTopBar(): Boolean =
    LocalConfiguration.current.screenHeightDp < AppDimens.compactHeightThreshold.value

/**
 * 全 App 统一顶栏滚动控制器：保证主界面、设置首页与所有设置子页、统计详情页、
 * 增改记录页的「大标题滚动折叠 + 渐变带滚动增强 + 矮屏紧凑小标题」行为完全一致。
 *
 * - 常规高度：绑定 [MiuixScrollBehavior]，启用大标题折叠，由 contentOffset 驱动背景带；
 * - 低高度（横屏 / 分屏小窗）：固定紧凑小标题，切到只读 [AppTopBarScrollObserver]，
 *   避免未绑定大标题高度限制时 nestedScroll 吞掉列表滚动。
 */
@Stable
class AppTopBarScrollState internal constructor(
    val compact: Boolean,
    val scrollBehavior: ScrollBehavior,
    private val observer: AppTopBarScrollObserver
) {
    val largeTitleEnabled: Boolean get() = !compact

    val isScrolled: Boolean
        get() = if (compact) observer.isScrolled else scrollBehavior.state.contentOffset < -1f

    val nestedScrollConnection: NestedScrollConnection
        get() = if (compact) observer.nestedScrollConnection else scrollBehavior.nestedScrollConnection

    /** 切换页面 / tab 时复位折叠与背景带状态 */
    fun reset() {
        observer.reset()
        scrollBehavior.state.contentOffset = 0f
        scrollBehavior.state.heightOffset = 0f
    }
}

@Composable
fun rememberAppTopBarScrollState(): AppTopBarScrollState {
    val compact = isCompactHeightTopBar()
    val scrollBehavior = MiuixScrollBehavior()
    val observer = rememberAppTopBarScrollObserver()
    return remember(compact, scrollBehavior, observer) {
        AppTopBarScrollState(compact, scrollBehavior, observer)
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

/**
 * 二级页统一 Snackbar：与 [AppTopBar] / 内容列同宽居中，卡片限宽 [AppDimens.snackbarMaxWidth]，
 * 横屏 / 平板下不会飘到屏幕角落；[endReserve] 用于右下角存在确认按钮时水平避让。
 */
@Composable
fun AppSnackbarHost(
    state: SnackbarHostState,
    modifier: Modifier = Modifier,
    endReserve: Dp = AppDimens.zero
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        SnackbarHost(
            state,
            modifier = modifier
                .widthIn(max = AppDimens.contentMaxWidth)
                .padding(end = endReserve),
            content = { data ->
                Snackbar(
                    data,
                    modifier = Modifier.widthIn(max = AppDimens.snackbarMaxWidth)
                )
            }
        )
    }
}
