package com.mars.overtime.ui.component

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import com.mars.overtime.ui.theme.AppBody1Medium
import com.mars.overtime.ui.theme.AppTitle3Semibold
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.FloatingActionButton
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.Album
import top.yukonga.miuix.kmp.icon.extended.Ok
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.mars.overtime.ui.theme.AppDimens
import com.mars.overtime.ui.theme.AppIconSize
import com.mars.overtime.ui.theme.AppShapes

/**
 * App 级复用组件层（基于 MiuiX 原语封装，尺寸/圆角/图标全部走令牌层）。
 *
 * 这是「全局 UI 统一」的落地载体：非设置页（首页 / 统计 / 增改 / 快速提报 / 关于 / 外观）
 * 不再直接拼裸 Card / Row / 图标，而是通过这里的标准件表达，保证视觉与交互一致。
 * 注意：本文件不重写任何 MiuiX 组件，只做组合与令牌收口。
 */

/**
 * 「入口加号 FAB」在屏幕上的锚点（距屏幕底部与右侧的距离）。
 *
 * 用途：点击首页右下角加号进入「添加记录」后，确认按钮必须落在同一个屏幕坐标，
 * 手指不需要在两页之间移动。MainScreen 每次布局把「实际使用的 FAB 底部 / 右侧偏移」
 * 发布进来，AddEditRecordPage 读取它摆放确认按钮——两页共用同一个值，而不是
 * 各自按经验写死一个 dp（普通底栏/悬浮底栏/导航栏 inset/横屏内容列对齐下都会算错）。
 *
 * 一致性判定标准：同一 BottomEnd 锚点 + 同一 end 边距（本对象的 [end]）
 * + 同一 bottom 边距（本对象的 [bottom]）+ 同一 [AppDimens.fabSize] 圆形尺寸。
 *
 * 状态放在 NavHost 上层，MainScreen 因导航被移出组合后值仍保留，
 * 直到下一次首页布局刷新。
 */
@Stable
class FabAnchorState(
    initialBottom: Dp = AppDimens.navBarHeight + AppDimens.pageVertical,
    initialEnd: Dp = AppDimens.pageHorizontal
) {
    var bottom: Dp by mutableStateOf(initialBottom)
    var end: Dp by mutableStateOf(initialEnd)
}

/** 兜底值仅在「未经过首页直接进入增改页」时生效（冷启动默认目的地仍是 main）。 */
val LocalFabAnchor = compositionLocalOf { FabAnchorState() }

/**
 * 图标统一规范（见下方 [SettingsActionItem] / [FeatureCell]）：
 * 设置页与关于页的入口、宫格图标一律走「单色主题色 + 无彩色底盒」，
 * 与底栏导航（选中=primary、未选中=onSurfaceVariant）、FAB 同一套图标语言，
 * 不再为每个功能堆一排水彩方块，避免列表底色杂乱。
 */

/**
 * 与入口加号 FAB 同构的确认按钮：形状 / 直径 / 图标尺寸全部复用 [AppFab] 的同一组令牌，
 * 只把图标换成 Ok（容器仍为主色）。位置由调用方按 [LocalFabAnchor] 对齐。
 */
@Composable
fun AppConfirmFab(onClick: () -> Unit, modifier: Modifier = Modifier) {
    FloatingActionButton(
        onClick = onClick,
        shape = AppShapes.pill,
        containerColor = MiuixTheme.colorScheme.primary,
        modifier = modifier.size(AppDimens.fabSize)
    ) {
        Icon(
            MiuixIcons.Ok,
            contentDescription = "保存",
            tint = MiuixTheme.colorScheme.onPrimary,
            modifier = Modifier.size(AppIconSize.md)
        )
    }
}

/**
 * 首页悬浮操作按钮：统一为单层实心强调色，形状/尺寸/图标全部走令牌层。
 * 始终单个圆形加号，单击与长按分别对应「普通提报 / 快速提报」两种入口，
 * 映射随「快速提报模式」开关反转：
 * - 开启快速提报：单击 → 快速提报，长按 → 普通提报；
 * - 关闭快速提报：单击 → 普通提报，长按 → 快速提报。
 * 即长按永远触发「非默认」的另一种提报，两种入口在任意开关状态下都可直达。
 *
 * 实现要点（长按失效的根治）：MiuiX FloatingActionButton 强制 onClick，内部 Surface 必挂
 * 一层 clickable 消费手势；任何叠加在外层的 pointerInput/detectTapGestures 都会因嵌套竞争
 * 收不到 onLongPress。因此这里改用「无 onClick 的 Surface 自绘视觉 + combinedClickable 单一
 * 手势入口」——单击与长按由同一个处理器接管，不再有嵌套消费，长按稳定触发；触发时附加
 * 系统震动 + 图标脉冲给出明确反馈。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppFab(
    quickSubmit: Boolean,
    onAddRecord: () -> Unit,
    onQuickSubmit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hapticFeedback = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    // 图标脉冲：长按触发后短暂放大，配合震动提示用户「已识别长按」
    var longPressPulse by remember { mutableStateOf(false) }
    LaunchedEffect(longPressPulse) {
        if (longPressPulse) {
            delay(220)
            longPressPulse = false
        }
    }
    val iconScale by animateFloatAsState(
        targetValue = if (longPressPulse) 1.22f else 1f,
        animationSpec = tween(durationMillis = 120),
        label = "FabLongPressPulse"
    )

    // 单击 = 默认入口，长按 = 另一种入口；映射随快速提报开关反转。
    // 开启：单击快速提报、长按普通提报；关闭：单击普通提报、长按快速提报。
    val primaryAction = if (quickSubmit) onQuickSubmit else onAddRecord
    val secondaryAction = if (quickSubmit) onAddRecord else onQuickSubmit
    // 唯一手势入口：combinedClickable 同时处理单击与长按，内部互斥，无嵌套消费问题。
    val clickableModifier = Modifier.combinedClickable(
        onClick = primaryAction,
        onLongClick = {
            longPressPulse = true
            scope.launch {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
            }
            secondaryAction()
        }
    )

    // 用无 onClick 的 Surface 画视觉（不挂内部 clickable），手势全部交给 clickableModifier。
    // 手势层必须放在 Surface 的 clip 之内：combinedClickable 默认 ripple 是矩形，
    // 若挂在 Surface 外层会被画成方形；放进 content 后被 pill 裁剪，波纹即为圆形。
    Surface(
        modifier = modifier,
        shape = AppShapes.pill,
        color = MiuixTheme.colorScheme.primary,
        shadowElevation = 4.dp
    ) {
        Box(
            modifier = Modifier
                .size(AppDimens.fabSize)
                .then(clickableModifier),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                MiuixIcons.Add,
                contentDescription = if (quickSubmit) "快速提报，长按添加记录" else "添加记录，长按快速提报",
                tint = MiuixTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .size(AppIconSize.md)
                    .graphicsLayer {
                        scaleX = iconScale
                        scaleY = iconScale
                    }
            )
        }
    }
}

/** 区块小标题（对齐设置页的 [SmallTitle]）。 */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    SmallTitle(text = title, modifier = modifier)
}

/**
 * 紧凑空状态（统计页无数据）：委托给 [AppEmptyState] 的 compact 分支。
 * 保留函数名以兼容既有调用点，但实现只维护一套，避免视觉规范逐渐漂移。
 */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier
) {
    AppEmptyState(
        icon = icon,
        title = title,
        subtitle = subtitle ?: "",
        compact = true,
        modifier = modifier
    )
}

/**
 * 圆形/胶囊容器：用于头像、色块、图标徽标等需要圆形成品的场景。
 * 默认裁剪为圆形（[AppShapes.pill]），调用方传入背景色与内容。
 */
@Composable
fun Pill(
    modifier: Modifier = Modifier,
    color: Color = MiuixTheme.colorScheme.surfaceContainer,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .clip(AppShapes.pill)
            .background(color),
        content = content
    )
}

/**
 * 全局「无记录」空状态：首页与记录页共用同一套插画、文案与主操作按钮。
 * 尺寸 / 圆角 / 图标 / 字重全部走令牌层，避免两页各自维护一份逐渐漂移的实现。
 */
@Composable
fun AppEmptyState(
    icon: ImageVector,
    onAction: (() -> Unit)? = null,
    title: String = "还没有加班记录",
    subtitle: String = "记录第一笔加班，从这里开始",
    actionText: String = "添加记录",
    compact: Boolean = false,
    modifier: Modifier = Modifier
) {
    if (compact) {
        // 统计页图表内嵌空态：小图标 + 标题 + 副标题，不占大块插画与按钮空间
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = AppDimens.spaceLg),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(AppDimens.spaceXs)
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(AppIconSize.lg)
            )
            Text(
                title,
                style = MiuixTheme.textStyles.title3,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    subtitle,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }
        return
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = AppDimens.spaceLg * 2),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AppDimens.spaceMd)
    ) {
        Box(
            modifier = Modifier.size(AppDimens.emptyCanvas),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(AppDimens.emptyCircle)
                    .clip(AppShapes.pill)
                    .background(MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.7f))
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(AppDimens.emptyDotLarge)
                    .offset(x = AppDimens.spaceXs, y = -AppDimens.spaceXs)
                    .clip(AppShapes.pill)
                    .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .size(AppDimens.emptyDotSmall)
                    .offset(x = -AppDimens.spaceSm, y = AppDimens.spaceXs)
                    .clip(AppShapes.pill)
                    .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.9f))
            )
            Icon(
                icon,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.primary,
                modifier = Modifier.size(AppDimens.emptyIcon)
            )
        }
        Text(
            text = title,
            style = AppTitle3Semibold(),
            color = MiuixTheme.colorScheme.onSurface
        )
        Text(
            text = subtitle,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
        if (onAction != null) {
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColorsPrimary(),
                cornerRadius = AppDimens.controlCorner,
                insideMargin = PaddingValues(
                    horizontal = AppDimens.fabExtendedHorizontal,
                    vertical = AppDimens.spaceXs
                )
            ) {
                Icon(
                    MiuixIcons.Add,
                    contentDescription = null,
                    modifier = Modifier.size(AppIconSize.xs)
                )
                Spacer(modifier = Modifier.width(AppDimens.spaceXxs))
                Text(actionText, style = AppBody1Medium())
            }
        }
    }
}
