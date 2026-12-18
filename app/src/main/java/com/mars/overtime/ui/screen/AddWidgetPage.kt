package com.mars.overtime.ui.screen

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.mars.overtime.data.model.OvertimeType
import com.mars.overtime.data.repository.OvertimeRepository
import com.mars.overtime.data.repository.SettingsRepository
import com.mars.overtime.data.repository.DEFAULT_HOME_LAYOUT
import com.mars.overtime.data.repository.WidgetPlacement
import com.mars.overtime.ui.snackbar.LocalSnackbarHostState
import com.mars.overtime.ui.snackbar.showCustomToast
import com.mars.overtime.ui.theme.AppDimens
import com.mars.overtime.ui.theme.AppIconSize
import com.mars.overtime.ui.theme.AppShapes
import com.mars.overtime.util.SalaryCalculator
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.extended.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 组件管理页：网格展示**全部**组件，点卡片即可添加 / 移除，已添加项以主色描边标识。
 *
 * - 1×1 组件一行两个（与首页网格尺寸一致）；2×1 / 2×2 大组件独占一行；
 * - 预览用当前真实数据实时渲染，所见即所得；
 * - 状态只有一个来源：homeLayout，点卡片切换后即时回写，不再需要独立的「添加」按钮与移除页。
 */
@Composable
fun AddWidgetPage(
    navController: NavHostController,
    repository: OvertimeRepository,
    settingsRepository: SettingsRepository
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = LocalSnackbarHostState.current

    val records by repository.getAllRecords().collectAsState(initial = emptyList())
    val layoutRaw by settingsRepository.homeLayout.collectAsState(initial = DEFAULT_HOME_LAYOUT)
    // 旧版本残留的自定义跨度统一归位到目录固定尺寸
    val layout = remember(layoutRaw) { normalizeLayout(layoutRaw) }
    val currentMonth = remember { SalaryCalculator.getCurrentYearMonth() }
    val agg = remember(records, currentMonth) { aggregateHome(records, currentMonth) }

    val typeColorWorkday by settingsRepository.typeColorWorkday.collectAsState(initial = 0xFF3482FF.toInt())
    val typeColorWeekend by settingsRepository.typeColorWeekend.collectAsState(initial = 0xFF34C759.toInt())
    val typeColorHoliday by settingsRepository.typeColorHoliday.collectAsState(initial = 0xFFFF7043.toInt())
    val typeColor: (OvertimeType) -> Color = { type ->
        when (type) {
            OvertimeType.WORKDAY -> Color(typeColorWorkday)
            OvertimeType.WEEKEND -> Color(typeColorWeekend)
            OvertimeType.HOLIDAY -> Color(typeColorHoliday)
        }
    }

    // 已添加集合是唯一状态来源；点卡片切换后 layout 由 flow 重组，描边即时刷新。
    val addedIds = remember(layout) { layout.mapTo(HashSet()) { it.id } }

    var filter by remember { mutableStateOf<WidgetCategory?>(null) }
    val shown = remember(filter) {
        if (filter == null) WIDGET_CATALOG else WIDGET_CATALOG.filter { it.category == filter }
    }

    fun persist(items: List<WidgetPlacement>) {
        scope.launch { settingsRepository.setHomeLayout(items) }
    }

    fun toggle(def: WidgetDef) {
        val isAdded = def.id in addedIds
        if (isAdded) {
            persist(layout.filter { it.id != def.id })
            scope.launch { snackbarHostState.showCustomToast("已移除「${def.title}」") }
        } else {
            persist(layout + WidgetPlacement(def.id, def.fixedSpanX, def.fixedSpanY))
            scope.launch { snackbarHostState.showCustomToast("已添加「${def.title}」") }
        }
    }

    SettingsScreen(
        title = "组件管理",
        onBack = { navController.popBackStack() },
        snackbarHostState = snackbarHostState
    ) {
        item {
            SettingsNote("点击卡片即可添加或移除，主色描边表示已添加到首页；1×1 组件一行两个，大组件独占一行。")
        }
        item {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = AppDimens.spaceXs),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip("全部 ${WIDGET_CATALOG.size}", filter == null) { filter = null }
                for (cat in WidgetCategory.values()) {
                    val count = WIDGET_CATALOG.count { it.category == cat }
                    if (count > 0) FilterChip("${cat.label} $count", filter == cat) { filter = cat }
                }
            }
        }

        for (cat in WidgetCategory.values()) {
            val group = shown.filter { it.category == cat }
            if (group.isEmpty()) continue
            item(key = "header_${cat.name}") {
                SmallTitle(text = cat.label)
            }
            // 1×1 两两成行；2×1 / 2×2 独占一行（大组件无法与邻居并排）
            val rows = chunkWidgetRows(group)
            items(items = rows, key = { row -> row.joinToString { it.id } }) { row ->
                BoxWithConstraints(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppDimens.pageHorizontal, vertical = AppDimens.spaceXs)
                ) {
                    val cellW = (maxWidth - AppDimens.groupSpacing) / 2
                    val boxMaxWidth = maxWidth
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(AppDimens.groupSpacing)
                    ) {
                        for (def in row) {
                            val w = if (def.fixedSpanX == 1) cellW else boxMaxWidth
                            val h = widgetCardHeight(def.fixedSpanY)
                            WidgetChoiceCard(
                                added = def.id in addedIds,
                                width = w,
                                height = h,
                                onClick = { toggle(def) }
                            ) { cardModifier ->
                                PreviewWidgetCard(
                                    id = def.id,
                                    agg = agg,
                                    month = currentMonth,
                                    typeColor = typeColor,
                                    modifier = cardModifier
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** 把一组组件切成展示行：连续两个 1×1 合并成一行，大组件单独成行。 */
internal fun chunkWidgetRows(group: List<WidgetDef>): List<List<WidgetDef>> {
    val rows = mutableListOf<List<WidgetDef>>()
    var i = 0
    while (i < group.size) {
        val first = group[i]
        if (first.fixedSpanX >= 2) {
            rows.add(listOf(first))
            i += 1
        } else {
            val second = if (i + 1 < group.size && group[i + 1].fixedSpanX == 1) group[i + 1] else null
            rows.add(if (second != null) listOf(first, second) else listOf(first))
            i += if (second != null) 2 else 1
        }
    }
    return rows
}

/**
 * 可点击的组件卡片：选中态用主色描边表达，内部渲染真实预览。
 *
 * 原右上角实心对勾会压住标题行右侧的 badge 数字（如「12 月」），且这是所见即所得的
 * 预览卡片，不宜为角标改动内部留白。改为在内容之上叠加一圈 2dp 主色描边：只占卡片
 * 边缘、不侵入文字区，选中与否一眼可辨，同时保持预览与首页真实卡片完全一致。
 */
@Composable
internal fun WidgetChoiceCard(
    added: Boolean,
    width: Dp,
    height: Dp,
    onClick: () -> Unit,
    content: @Composable (Modifier) -> Unit
) {
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .clip(AppShapes.radiusMd)
            .clickable(onClick = onClick)
    ) {
        content(Modifier.fillMaxSize())
        // 描边叠加在预览内容之上，避免被卡片自身背景盖住
        if (added) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(2.dp, MiuixTheme.colorScheme.primary, AppShapes.radiusMd)
            )
        }
    }
}

@Composable
private fun FilterChip(text: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        color = if (selected) MiuixTheme.colorScheme.primary
        else MiuixTheme.colorScheme.secondaryContainer,
        contentColor = if (selected) MiuixTheme.colorScheme.onPrimary
        else MiuixTheme.colorScheme.onSurface,
        shape = AppShapes.pill
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}
