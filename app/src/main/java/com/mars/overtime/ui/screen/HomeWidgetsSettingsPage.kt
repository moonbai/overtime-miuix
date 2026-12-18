package com.mars.overtime.ui.screen

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.mars.overtime.ui.theme.AppShapes
import com.mars.overtime.util.SalaryCalculator
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Surface
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.*
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 首页小组件配置页（单层合并）：
 * - 概览卡展示模式：总览（时长/薪资/条数）或 分类（净时长 + 分类型工时条）；
 * - 组件管理：一屏列出全部组件网格，点卡片即可添加 / 移除，已添加项以主色描边标识，
 *   1×1 一行两个、大组件独占一行。原先「已添加列表 → 再进添加页」的两层结构已合并。
 */
@Composable
fun HomeWidgetsSettingsPage(
    navController: NavHostController,
    repository: OvertimeRepository,
    settingsRepository: SettingsRepository
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = LocalSnackbarHostState.current

    val overviewMode by settingsRepository.homeOverviewMode.collectAsState(initial = "total")
    val layoutRaw by settingsRepository.homeLayout.collectAsState(initial = DEFAULT_HOME_LAYOUT)
    // 尺寸由目录固定，读取时统一校正旧版本残留的自定义跨度
    val layout = remember(layoutRaw) { normalizeLayout(layoutRaw) }
    val addedIds = remember(layout) { layout.mapTo(HashSet()) { it.id } }

    // 真实数据聚合：让每张组件卡片都按当前数据渲染「实际样子」，与首页完全一致
    val records by repository.getAllRecords().collectAsState(initial = emptyList())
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

    var filter by remember { mutableStateOf<WidgetCategory?>(null) }
    val shown = remember(filter) {
        if (filter == null) WIDGET_CATALOG else WIDGET_CATALOG.filter { it.category == filter }
    }

    fun persist(items: List<WidgetPlacement>) {
        scope.launch { settingsRepository.setHomeLayout(items) }
    }

    fun toggle(def: WidgetDef) {
        if (def.id in addedIds) {
            persist(layout.filter { it.id != def.id })
            scope.launch { snackbarHostState.showCustomToast("已移除「${def.title}」") }
        } else {
            persist(layout + WidgetPlacement(def.id, def.fixedSpanX, def.fixedSpanY))
            scope.launch { snackbarHostState.showCustomToast("已添加「${def.title}」") }
        }
    }

    SettingsScreen(
        title = "首页小组件",
        onBack = { navController.popBackStack() },
        snackbarHostState = snackbarHostState
    ) {
        item {
            SettingsGroup(title = "概览卡展示") {
                listOf(
                    "total" to Pair("总览", "总时长 · 预估薪资 · 记录数"),
                    "by_type" to Pair("分类", "净时长与薪资，附分类型工时条")
                ).forEach { (mode, meta) ->
                    BasicComponent(
                        title = meta.first,
                        summary = meta.second,
                        endActions = if (overviewMode == mode) {
                            { Icon(MiuixIcons.Ok, contentDescription = "已选择", tint = MiuixTheme.colorScheme.primary) }
                        } else null,
                        onClick = {
                            scope.launch {
                                settingsRepository.setHomeOverviewMode(mode)
                            }
                        }
                    )
                }
            }
        }

        item {
            SettingsNote("点卡片添加或移除，主色描边表示已添加；1×1 一行两个，大组件独占一行。")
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
                WidgetCategory.values().forEach { cat ->
                    val count = WIDGET_CATALOG.count { it.category == cat }
                    if (count > 0) FilterChip("${cat.label} $count", filter == cat) { filter = cat }
                }
            }
        }

        WidgetCategory.values().forEach { cat ->
            val group = shown.filter { it.category == cat }
            if (group.isEmpty()) return@forEach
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
