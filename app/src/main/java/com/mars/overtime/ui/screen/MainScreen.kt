package com.mars.overtime.ui.screen

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.navigation.NavHostController
import com.mars.overtime.data.repository.OvertimeRepository
import com.mars.overtime.data.repository.SettingsRepository
import com.mars.overtime.ui.component.AppFab
import com.mars.overtime.ui.component.AppSnackbarHost
import com.mars.overtime.ui.component.AppTopBar
import com.mars.overtime.ui.component.AppTopBarIconButton
import com.mars.overtime.ui.component.rememberAppTopBarScrollObserver
import com.mars.overtime.ui.component.LocalFabAnchor
import com.mars.overtime.ui.component.LocalRecords
import com.mars.overtime.ui.snackbar.LocalSnackbarHostState
import com.mars.overtime.ui.snackbar.showCustomToast
import com.mars.overtime.ui.theme.AppDimens
import com.mars.overtime.ui.theme.AppIconSize
import com.mars.overtime.ui.theme.AppShapes
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.*
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.mars.overtime.util.rememberBlurEnabled
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.*
import com.mars.overtime.ui.icon.AppIcons
import com.mars.overtime.ui.icon.Home
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun MainScreen(
    navController: NavHostController,
    repository: OvertimeRepository,
    settingsRepository: SettingsRepository,
    shortcutEventToken: String? = null,
    shortcutEventKind: String? = null
) {
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    val bottomBarStyle by settingsRepository.bottomBarStyle.collectAsState(initial = "ICON_TEXT")
    val useFloatingNav by settingsRepository.useFloatingNav.collectAsState(initial = false)
    val floatingNavBottomOffset by settingsRepository.floatingNavBottomOffset
        .collectAsState(initial = 5)
    val quickSubmit by settingsRepository.quickSubmit.collectAsState(initial = false)
    val blurSupported = rememberBlurEnabled()
    // 横屏手机等低高度形态：顶栏固定为小标题（省去约 40dp 大标题空间，首屏多显示一行卡片）；
    // 折叠屏展开 / 平板 / 竖屏手机仍保持 MIUIX 大标题滚动折叠
    val compactHeight = androidx.compose.ui.platform.LocalConfiguration.current
        .screenHeightDp < AppDimens.compactHeightThreshold.value
    // 矮屏使用只读滚动观察器：不消费滚动、不依赖大标题折叠高度，避免无界 heightOffset 吞掉列表滚动
    val topBarScroll = rememberAppTopBarScrollObserver()

    // 首页是否存在记录：决定 FAB 是否显示。未添加任何记录时隐藏右下角 FAB，
    // 由首页空状态的主操作按钮承担「添加」入口，避免未记录时首页出现三个按钮；
    // 存在记录时显示 FAB、隐藏首页空状态（与用户预期「有记录时悬浮出现」一致）。
    // 只订阅 COUNT(*)：首页仅用它决定 FAB 显隐，订阅全表会在每次记录变更时拉回整张表
    val recordCount by repository.observeRecordCount().collectAsState(initial = 0)
    val hasRecords = recordCount > 0
    // 常驻页面共用一份记录快照：首页/记录/统计/快速提报不再各自订阅全表 Flow
    val sharedRecords = repository.getAllRecords().collectAsState(initial = null)
    val context = androidx.compose.ui.platform.LocalContext.current

    // 快速提报对话框显隐。用 rememberSaveable：NavHost 重建 main 时弹窗状态不丢。
    var showQuickSubmit by rememberSaveable { mutableStateOf(false) }

    // 桌面 shortcut：Activity 在启动锁放行后发一个一次性 token。
    // token 留在 Activity 层，MainScreen 无论因导航被重建多少次都不会丢动作；
    // 本地记录已处理 token，保证同一事件只弹一次 / 只切一次 tab。
    var lastHandledShortcutToken by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(shortcutEventToken) {
        val token = shortcutEventToken ?: return@LaunchedEffect
        if (token == lastHandledShortcutToken) return@LaunchedEffect
        lastHandledShortcutToken = token
        when (shortcutEventKind) {
            "quick_submit" -> showQuickSubmit = true
            "records" -> selectedTab = 1
        }
    }
    val snackbarHostStateForQuick = LocalSnackbarHostState.current
    val quickScope = rememberCoroutineScope()

    // 首页列表状态由 MainScreen 持有：重复点击「首页」tab 时平滑回到顶部，
    // 记录多、下滑很深时无需手动一路滚回。记录页同理。
    val homeListState = rememberLazyListState()
    val recordsListState = rememberLazyListState()
    val scrollScope = rememberCoroutineScope()
    fun scrollHomeToTop() {
        scrollScope.launch { homeListState.animateScrollToItem(0) }
    }
    fun scrollRecordsToTop() {
        scrollScope.launch { recordsListState.animateScrollToItem(0) }
    }

    // 普通底栏显示模式（miuix 0.9.3：NavigationBarDisplayMode.TextOnly 已移除，仅保留图标/图标+文字）
    val navMode = when (bottomBarStyle) {
        "ICON_ONLY" -> NavigationBarDisplayMode.IconOnly
        else -> NavigationBarDisplayMode.IconAndText
    }

    // 悬浮/普通底栏的高斯模糊背景层：捕获页面内容作为毛玻璃源
    val navBackdrop = rememberLayerBackdrop()
    val snackbarHostState = LocalSnackbarHostState.current
    // MIUIX 顶栏滚动联动：大标题随内容滚动折叠，背景带随滚动增强
    val scrollBehavior = MiuixScrollBehavior()
    // 切换 tab 时复位顶栏折叠状态，避免把上一个 tab 的滚动位置带到新 tab
    // （否则新 tab 明明在顶部，顶栏却因残留的 contentOffset 保持强遮罩/折叠态）
    LaunchedEffect(selectedTab) {
        scrollBehavior.state.contentOffset = 0f
        scrollBehavior.state.heightOffset = 0f
        topBarScroll.reset()
    }

    // 系统导航栏（手势条）底部安全间距，避免底栏被遮挡
    val navBarInset = WindowInsets.navigationBars
        .only(WindowInsetsSides.Bottom)
        .asPaddingValues()
        .calculateBottomPadding()

    // 悬浮底栏：与屏幕底部的距离由外观设置控制（0..64dp），胶囊自身高度固定。
    // 以下留白 / FAB / Snackbar 位置全部基于这两个值联动，调节后整体不会错位。
    val floatingBarOffset = floatingNavBottomOffset.dp
    val floatingBarHeight = AppDimens.navBarHeight
    // 悬浮底栏「彻底悬浮」时，各页面列表需补充的底部留白（离底间距 + 估算高度 + 余量），
    // 保证末项（如「关于」）可滚动至悬浮底栏之上，不被遮挡。
    val floatingBottomReserve = floatingBarOffset + AppDimens.navBarHeight + AppDimens.navBarBottomReserve

    // FAB 的水平/垂直留白与首页、统计、设置页的卡片边距统一（16dp），
    // 避免右下角按钮与列表卡片右边缘错开。
    val floatingFabBottom = navBarInset + floatingBarOffset + floatingBarHeight +
        AppDimens.pageVertical
    // 普通模式的底部距离改为在 content 内用 Scaffold 实测的 bottomBar 高度计算：
    // 旧实现硬编码「64dp 底栏 + 24dp 间距」，在图标+文字底栏 / 大字体 / 不同 ROM 上
    // 会与底栏重叠或悬得过高。

    // 旧实现把提示整体抬到 FAB 顶部之上（约 88dp，悬浮底栏模式更高），
    // 结果「已删除 N 条记录」浮在屏幕中部、离操作区太远。改为：
    // 纵向只保留避让底栏的小幅上移，横向把 Host 可绘制区域从右侧收窄并给卡片限宽，
    // 让提示偏左显示，从水平方向绕开右下角的悬浮加号，不再拦截 FAB 触摸。
    val snackbarLift = AppDimens.spaceXs +
        (if (useFloatingNav) navBarInset + floatingBarOffset + floatingBarHeight else 0.dp)

    val currentTabTitle = when (selectedTab) {
        0 -> "首页"
        1 -> "记录"
        2 -> "统计"
        else -> "设置"
    }

    Scaffold(
        // 横屏下把侧边刘海 / 导航栏纳入 contentWindowInsets，避免 FAB 与悬浮底栏被遮挡
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        snackbarHost = {
            // 统一提示条：横屏收敛在内容列内居中并水平避开右下角 FAB
            AppSnackbarHost(
                snackbarHostState,
                modifier = Modifier.padding(bottom = snackbarLift),
                endReserve = AppDimens.snackbarEndReserve
            )
        },
        topBar = {
            AppTopBar(
                title = currentTabTitle,
                largeTitle = if (compactHeight) null else currentTabTitle,
                scrollBehavior = if (compactHeight) null else scrollBehavior,
                isContentScrolled = if (compactHeight) topBarScroll.isScrolled
                else scrollBehavior.state.contentOffset < -1f,
                backdrop = navBackdrop,
                blurSupported = blurSupported
            )
        },
        // 普通底栏：高斯模糊背景
        bottomBar = {
            if (!useFloatingNav) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .textureBlur(
                            backdrop = navBackdrop,
                            shape = AppShapes.radiusZero,
                            blurRadius = 40f,
                            enabled = blurSupported
                        )
                ) {
                    NavigationBar(
                        modifier = Modifier.background(Color.Transparent),
                        mode = navMode,
                        color = if (blurSupported) Color.Transparent else MiuixTheme.colorScheme.surfaceContainer
                    ) {
                        NavigationBarItem(
                            selected = selectedTab == 0,
                            onClick = {
                                // 已在首页时再次点击（即双击的第二次）回到列表顶部
                                if (selectedTab == 0) scrollHomeToTop() else selectedTab = 0
                            },
                            icon = AppIcons.Home,
                            label = "首页"
                        )
                        NavigationBarItem(
                            selected = selectedTab == 1,
                            onClick = {
                                if (selectedTab == 1) scrollRecordsToTop() else selectedTab = 1
                            },
                            icon = MiuixIcons.Notes,
                            label = "记录"
                        )
                        NavigationBarItem(
                            selected = selectedTab == 2,
                            onClick = { selectedTab = 2 },
                            icon = MiuixIcons.Months,
                            label = "统计"
                        )
                        NavigationBarItem(
                            selected = selectedTab == 3,
                            onClick = { selectedTab = 3 },
                            icon = MiuixIcons.Settings,
                            label = "设置"
                        )
                    }
                }
            }
        }
    ) { paddingValues ->
        CompositionLocalProvider(LocalRecords provides sharedRecords) {
        // 普通底栏模式：FAB 底部偏移取 Scaffold 实测的底栏高度 + 统一间距
        val normalFabBottom = paddingValues.calculateBottomPadding() +
            AppDimens.pageVertical

        // 入口加号 FAB 的「实际」底部偏移：统一发布给「添加记录」页的确认按钮。
        // 普通底栏取 Scaffold 实测高度、悬浮底栏取胶囊几何 + 导航栏 inset，
        // 两页共用同一个测量值，确认按钮才能落在与加号完全相同的屏幕坐标。
        val activeFabBottom = if (useFloatingNav) floatingFabBottom else normalFabBottom
        val fabAnchor = LocalFabAnchor.current

        // 内容层不再用 Scaffold 的 top/bottom padding 把列表夹在两栏之间：
        // 否则顶栏/底栏背后没有内容可采样，textureBlur 只能模糊到一片空白，
        // 视觉上就是纯色块而不是毛玻璃。改为内容层铺满整屏（延伸到栏背后），
        // 由各页面列表自己用 contentPadding 给首项/末项留出避让空间。
        val topReserve = paddingValues.calculateTopPadding()
        val bottomReserve = if (useFloatingNav) {
            floatingBottomReserve
        } else {
            paddingValues.calculateBottomPadding()
        }
        val contentPadding = PaddingValues(
            start = paddingValues.calculateStartPadding(LocalLayoutDirection.current),
            end = paddingValues.calculateEndPadding(LocalLayoutDirection.current)
        )

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            // 横屏 / 平板下 FAB 横向对齐居中内容列的右边缘，不与内容列脱节。
            // 内容列在 Scaffold 的水平 inset 之后限宽居中，因此先扣掉 start/end inset，
            // 再算居中余量；此前直接比较 maxWidth 会在横屏侧边刘海下重复计入 endInset。
            val startInset = paddingValues.calculateStartPadding(LocalLayoutDirection.current)
            val endInset = paddingValues.calculateEndPadding(LocalLayoutDirection.current)
            val availableWidth = (maxWidth - startInset - endInset).coerceAtLeast(0.dp)
            val contentWidth = minOf(availableWidth, AppDimens.contentMaxWidth)
            val activeFabEnd = (availableWidth - contentWidth) / 2 +
                AppDimens.pageHorizontal + endInset
            SideEffect {
                fabAnchor.bottom = activeFabBottom
                fabAnchor.end = activeFabEnd
            }

            // 页面内容层（铺满整屏，同时作为顶栏 / 底栏 / FAB 毛玻璃的采样源）
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .layerBackdrop(navBackdrop)
                    .nestedScroll(
                        if (compactHeight) topBarScroll.nestedScrollConnection
                        else scrollBehavior.nestedScrollConnection
                    )
            ) {
                // 内容列限宽居中：竖屏手机不受影响，横屏不再把卡片拉成超宽长条
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxSize()
                        .padding(contentPadding)
                        .widthIn(max = AppDimens.contentMaxWidth)
                ) {
                when (selectedTab) {
                    0 -> HomePage(
                        navController = navController,
                        repository = repository,
                        settingsRepository = settingsRepository,
                        onOpenRecords = { selectedTab = 1 },
                        topReserve = topReserve,
                        bottomReserve = bottomReserve,
                        listState = homeListState
                    )
                    1 -> RecordsPage(
                        navController = navController,
                        repository = repository,
                        settingsRepository = settingsRepository,
                        topReserve = topReserve,
                        bottomReserve = bottomReserve,
                        listState = recordsListState
                    )
                    2 -> StatisticsPage(
                        navController = navController,
                        repository = repository,
                        settingsRepository = settingsRepository,
                        topReserve = topReserve,
                        bottomReserve = bottomReserve
                    )
                    3 -> SettingsPage(
                        navController = navController,
                        topReserve = topReserve,
                        bottomReserve = bottomReserve
                    )
                }
                }
            }

            // 悬浮底栏（叠加层）：自定义胶囊 + MIUIX 风格液态选中指示器
            if (useFloatingNav) {
                LiquidFloatingNavBar(
                    selectedTab = selectedTab,
                    onTabSelected = { index ->
                        // 与普通底栏保持一致：重复点击「首页 / 记录」回到对应列表顶部
                        if (index == selectedTab) {
                            when (index) {
                                0 -> scrollHomeToTop()
                                1 -> scrollRecordsToTop()
                            }
                        } else selectedTab = index
                    },
                    backdrop = navBackdrop,
                    blurSupported = blurSupported,
                    bottomOffset = floatingBarOffset,
                    navBarInset = navBarInset,
                    // 悬浮底栏此前硬编码只画图标，导致外观设置里的「图标+文字」无效。
                    // 与普通底栏共用同一份 bottomBarStyle 判定，两种底栏表现一致。
                    showLabel = navMode == NavigationBarDisplayMode.IconAndText,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .widthIn(max = AppDimens.floatingNavMaxWidth)
                )

                // 悬浮模式首页 FAB：位于悬浮底栏上方；未添加任何记录时隐藏
                if (hasRecords && (selectedTab == 0 || selectedTab == 1)) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = activeFabEnd, bottom = activeFabBottom)
                    ) {
                        AppFab(
                            quickSubmit = quickSubmit,
                            onAddRecord = {
                                // 连点加号时避免把多个 add_record 实例压入回退栈
                                navController.navigate("add_record") { launchSingleTop = true }
                            },
                            onQuickSubmit = { showQuickSubmit = true }
                        )
                    }
                }
            }

            // 普通模式首页 FAB：位于普通底栏上方；未添加任何记录时隐藏
            if (!useFloatingNav && hasRecords && (selectedTab == 0 || selectedTab == 1)) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = AppDimens.pageHorizontal, bottom = activeFabBottom)
                ) {
                    AppFab(
                        quickSubmit = quickSubmit,
                        onAddRecord = {
                            // 连点加号时避免把多个 add_record 实例压入回退栈
                            navController.navigate("add_record") { launchSingleTop = true }
                        },
                        onQuickSubmit = { showQuickSubmit = true }
                    )
                }
            }

            // 快速提报对话框：必须位于 Scaffold 内容（fillMaxSize Box）内作为 descendant，
            // 否则 OverlayDialog 默认 renderInRootScaffold 在兄弟层级找不到根 Scaffold，弹窗不渲染
            QuickSubmitSheet(
                show = showQuickSubmit,
                repository = repository,
                settingsRepository = settingsRepository,
                context = context,
                onDismiss = { showQuickSubmit = false },
                onSaved = { message ->
                    quickScope.launch {
                        snackbarHostStateForQuick.showCustomToast(message)
                    }
                }
            )
        }
        } // CompositionLocalProvider(LocalRecords)
    }
}
/**
 * 悬浮胶囊底栏 —— 移植 MIUIX 0.9.5 GlassNavigationBar 的外观逻辑到 0.9.4 依赖。
 *
 * 外观要点（见 miuix-glass/GlassNavigationBar + GlassNavigationIndicator + GlassPress）：
 * - 选中气泡常态接近底栏高度，按压时纵向放大 1.4x / 横向 1.26x，明显溢出胶囊形成液态凸起；
 * - 气泡不受胶囊 clip 约束：背景层单独裁剪，气泡与内容分层绘制，放大后不被裁掉；
 * - 气泡内容：按下时放大 + tint 过渡 + 透明度反馈（放大的是气泡内的东西）；
 * - 拖拽：按下即移动气泡到目标 tab，跟手跟随，松手才提交；
 * - 动画物理：用 Compose 标准 spring 等效官方 folmeSpring(damping, response) 参数。
 *
 * 性能：气泡位置/缩放用 [Animatable] 配合 graphicsLayer 在绘制阶段读取，
 * 动画期间不重组整个胶囊，避免 textureBlur 的 RuntimeShader 层被重建。
 *
 * @param showLabel 是否显示图标下方文字，与外观设置 bottomBarStyle 联动。
 */
@Composable
private fun LiquidFloatingNavBar(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    backdrop: top.yukonga.miuix.kmp.blur.LayerBackdrop,
    blurSupported: Boolean,
    bottomOffset: Dp,
    navBarInset: Dp,
    showLabel: Boolean,
    modifier: Modifier = Modifier
) {
    val items = listOf(
        AppIcons.Home to "首页",
        MiuixIcons.Notes to "记录",
        MiuixIcons.Months to "统计",
        MiuixIcons.Settings to "设置"
    )
    val lastIndex = items.lastIndex

    // 指示器位置（单位：tab 索引，允许小数跟手）
    val indicatorPos = remember { Animatable(selectedTab.toFloat()) }
    val animScope = rememberCoroutineScope()
    var pressedIndex by remember { mutableIntStateOf(-1) }
    var visualIndex by remember { mutableIntStateOf(selectedTab) }
    var isDragging by remember { mutableStateOf(false) }

    // 官方物理参数等效：folmeSpring(damping, response) -> spring(dampingRatio, stiffness)
    // stiffness 由 response 换算：ω = 2π/response，stiffness = ω²（mass=1）
    fun navIndicator() = spring<Float>(dampingRatio = 0.75f, stiffness = 620f)   // response 0.25，切换干脆
    fun navDragFollow() = spring<Float>(dampingRatio = 1f, stiffness = 2200f)     // 临界阻尼，跟手不拖尾
    fun pressDown() = spring<Float>(dampingRatio = 0.99f, stiffness = 1755f)     // response 0.15
    fun pressUp() = spring<Float>(dampingRatio = 0.99f, stiffness = 439f)        // response 0.3

    // 外部 tab 变化（非本组件拖拽触发）时用官方 leading 弹簧滑过去；拖拽中不干预，避免与跟手动画打架
    LaunchedEffect(selectedTab) {
        if (!isDragging) {
            val target = selectedTab.toFloat()
            if (abs(indicatorPos.value - target) > 0.01f) {
                indicatorPos.animateTo(target, animationSpec = navIndicator())
            }
        }
        visualIndex = selectedTab
    }

    BoxWithConstraints(
        modifier = modifier
            .padding(bottom = navBarInset + bottomOffset)
            .padding(horizontal = AppDimens.pageHorizontal * 2)
            .fillMaxWidth()
            .height(AppDimens.navBarHeight)
    ) {
        val itemWidthPx = with(LocalDensity.current) { (maxWidth / items.size).toPx() }
        val bubblePressed = pressedIndex >= 0

        // 胶囊背景层：clip 只作用于背景，气泡放到外层不受裁剪，才能放大溢出底栏
        Box(
            modifier = Modifier
                .fillMaxSize()
                .textureBlur(
                    backdrop = backdrop,
                    shape = AppShapes.navBar,
                    blurRadius = 40f,
                    enabled = blurSupported
                )
                .clip(AppShapes.navBar)
                .background(
                    if (blurSupported) MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.3f)
                    else MiuixTheme.colorScheme.surfaceContainer
                )
                // 液态玻璃边缘高光
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.28f),
                            Color.White.copy(alpha = 0.04f),
                            Color.White.copy(alpha = 0.28f)
                        )
                    ),
                    shape = AppShapes.navBar
                )
        )

        // 选中气泡：不在背景的 clip 内，按压放大时可溢出胶囊形成液态凸起
        LiquidIndicator(
            position = { indicatorPos.value },
            itemWidthPx = itemWidthPx,
            pressed = bubblePressed,
            pressDownSpec = pressDown(),
            pressUpSpec = pressUp(),
            modifier = Modifier.align(Alignment.CenterStart)
        )

        Row(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(itemWidthPx) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (size.width <= 0f) return@awaitEachGesture
                        val downIndex = (down.position.x / itemWidthPx).toInt().coerceIn(0, lastIndex)
                        pressedIndex = downIndex
                        isDragging = true

                        // 关键修复：按下即把气泡移动到按下的 tab（点击任意位置气泡都滑过去）
                        animScope.launch {
                            indicatorPos.animateTo(downIndex.toFloat(), animationSpec = navIndicator())
                        }
                        visualIndex = downIndex

                        // 抓取锚点基于「按下后气泡所在的 tab」，而非气泡旧位置。
                        // 这样点击 tab 3 时气泡先到 3，再以 3 为基准跟手，不会被钉在旧位置。
                        val grabOffset = down.position.x / itemWidthPx - downIndex.toFloat()
                        var currentPos = downIndex.toFloat()

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                // 松手才提交选择（官方：拖拽只预览，松手提交一次）
                                val target = currentPos.roundToInt().coerceIn(0, lastIndex)
                                isDragging = false
                                onTabSelected(target)
                                animScope.launch {
                                    indicatorPos.animateTo(target.toFloat(), animationSpec = navIndicator())
                                }
                                visualIndex = target
                                pressedIndex = -1
                                break
                            }
                            if (abs(change.position.x - change.previousPosition.x) < 0.5f) continue
                            change.consume()
                            // 气泡位置 = 手指位置 - 抓取锚点，保持抓住的那一点跟手
                            val fingerPos = change.position.x / itemWidthPx
                            val newPos = (fingerPos - grabOffset).coerceIn(0f, lastIndex.toFloat())
                            currentPos = newPos
                            // 用临界阻尼弹簧平滑跟随（animateTo 自动取消上一次，天然串行不打架）
                            animScope.launch {
                                indicatorPos.animateTo(newPos, animationSpec = navDragFollow())
                            }
                            val nextIndex = newPos.roundToInt().coerceIn(0, lastIndex)
                            if (nextIndex != visualIndex) visualIndex = nextIndex
                        }
                    }
                }
        ) {
            items.forEachIndexed { index, (icon, label) ->
                // 官方外观：按压时内容放大（用户诉求）+ tint 颜色过渡 + PressAlpha 透明度反馈
                val pressed = pressedIndex == index
                val contentScale by animateFloatAsState(
                    targetValue = if (pressed) 1.14f else 1f,
                    animationSpec = spring(
                        dampingRatio = 0.99f,
                        stiffness = if (pressed) 1755f else 439f
                    ),
                    label = "nav_content_scale_$index"
                )
                val contentAlpha by animateFloatAsState(
                    targetValue = if (pressed) 0.6f else 1f,
                    animationSpec = tween(durationMillis = 150),
                    label = "nav_content_alpha_$index"
                )
                val tint by animateColorAsState(
                    targetValue = if (visualIndex == index) MiuixTheme.colorScheme.primary
                    else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    animationSpec = tween(durationMillis = 300),
                    label = "nav_content_tint_$index"
                )
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = 4.dp, vertical = 6.dp)
                        .graphicsLayer {
                            scaleX = contentScale
                            scaleY = contentScale
                            alpha = contentAlpha
                        }
                ) {
                    if (showLabel) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                icon,
                                contentDescription = null,
                                tint = tint,
                                modifier = Modifier.size(AppIconSize.md)
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = label,
                                style = MiuixTheme.textStyles.footnote1,
                                color = tint,
                                fontWeight = if (visualIndex == index) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1
                            )
                        }
                    } else {
                        Icon(
                            icon,
                            contentDescription = label,
                            tint = tint,
                            modifier = Modifier.size(AppIconSize.lg)
                        )
                    }
                }
            }
        }
    }
}

/**
 * 选中气泡：液态玻璃指示器。
 * - 位置用 graphicsLayer.translationX，绘制阶段读取，不触发重组；
 * - 常态接近底栏高度，按压时纵向放大 1.4x / 横向 1.26x，明显溢出胶囊；
 * - 填充色静止 / 按压两态做颜色过渡，配上下渐变模拟玻璃厚度。
 */
@Composable
private fun LiquidIndicator(
    position: () -> Float,
    itemWidthPx: Float,
    pressed: Boolean,
    pressDownSpec: SpringSpec<Float>,
    pressUpSpec: SpringSpec<Float>,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    // 气泡几何：宽度略小于一个 item，高度接近底栏（按压放大后溢出）
    val bubbleWidth = with(density) { itemWidthPx.toDp() } - 8.dp
    val bubbleHeight = AppDimens.navBarHeight - 8.dp

    // 按压进度 0..1：纵向放大幅度大于横向，形成向上凸起的液态感
    val pressProgress by animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = if (pressed) pressDownSpec else pressUpSpec,
        label = "nav_indicator_press_progress"
    )

    // 填充色：静止 / 按压两态，提高不透明度让液态更明显
    val baseFill = MiuixTheme.colorScheme.primary.copy(alpha = 0.32f)
    val pressedFill = MiuixTheme.colorScheme.primary.copy(alpha = 0.55f)
    val fill by animateColorAsState(
        targetValue = if (pressed) pressedFill else baseFill,
        animationSpec = spring(dampingRatio = 1f, stiffness = 987f),
        label = "nav_indicator_fill"
    )
    // 上下渐变模拟玻璃厚度
    val topFill = fill
    val bottomFill = fill.copy(alpha = fill.alpha * 0.45f)

    Box(
        modifier = modifier
            .size(width = bubbleWidth, height = bubbleHeight)
            .graphicsLayer {
                translationX = position() * itemWidthPx + with(density) { 4.dp.toPx() }
                scaleX = 1f + pressProgress * 0.26f
                scaleY = 1f + pressProgress * 0.40f
            }
            .clip(AppShapes.indicator)
            .drawBehind {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(topFill, bottomFill)
                    )
                )
            }
    )
}
