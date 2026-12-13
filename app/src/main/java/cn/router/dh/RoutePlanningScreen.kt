@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package cn.router.dh

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.router.dh.roadbook.RoadbookDestination
import cn.router.dh.roadbook.RoutePlan
import cn.router.dh.roadbook.RoutePlanningOutcome
import cn.router.dh.roadbook.RoutePlanningRepository
import cn.router.dh.roadbook.RoutePlanningRequest
import cn.router.dh.transit.TransitStopSelection
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

@Composable
fun RoutePlanningScreen(
    origin: TransitStopSelection?,
    destination: RoadbookDestination?,
    repository: RoutePlanningRepository,
    onCancel: () -> Unit,
    onConfirm: (RoutePlan) -> Unit,
    onCreateRoadbook: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var plans by rememberSaveable(origin, destination) { mutableStateOf(emptyList<RoutePlan>()) }
    var selectedPlanId by rememberSaveable(origin, destination) { mutableStateOf<String?>(null) }
    var isLoading by rememberSaveable(origin, destination) { mutableStateOf(false) }
    var message by rememberSaveable(origin, destination) { mutableStateOf<String?>(null) }
    var discardConfirmation by rememberSaveable { mutableStateOf(false) }
    var expandedPlanId by remember(origin, destination) { mutableStateOf<String?>(null) }
    var planningJob by remember { mutableStateOf<Job?>(null) }

    fun runPlanning() {
        planningJob?.cancel()
        planningJob = null
        val selectedOrigin = origin
        val selectedDestination = destination
        plans = emptyList()
        selectedPlanId = null
        expandedPlanId = null
        if (selectedOrigin == null || selectedDestination == null) {
            isLoading = false
            return
        }
        val originLocation = selectedOrigin.stop.location
        if (originLocation == null) {
            plans = emptyList()
            isLoading = false
            message = "所选公交站点缺少坐标，无法规划。请返回 F001 选择有位置数据的站点。"
            return
        }
        if (originLocation == selectedDestination.location) {
            plans = emptyList()
            isLoading = false
            message = "起点和最终目的地点位置相同，无法形成路线。请返回并重新选择起点。"
            return
        }
        planningJob = scope.launch {
            val currentJob = currentCoroutineContext().job
            isLoading = true
            message = "正在规划公交路线…"
            try {
                when (val outcome = repository.plan(RoutePlanningRequest(selectedOrigin, selectedDestination))) {
                    is RoutePlanningOutcome.Success -> {
                        val request = RoutePlanningRequest(selectedOrigin, selectedDestination)
                        val validPlans = outcome.plans
                            .filter(request::accepts)
                            .distinctBy(RoutePlan::id)
                            .take(3)
                        plans = validPlans
                        selectedPlanId = validPlans.firstOrNull()?.id
                        message = when {
                            validPlans.isNotEmpty() && repository.isDevelopmentData ->
                                "以下为虚构开发样例路线，仅验证页面交互，不代表实际公共交通线路。"
                            validPlans.isNotEmpty() -> null
                            outcome.plans.isNotEmpty() -> "路线服务返回的信息不完整，或起终点与本次请求不符，暂不能确认这些路线。"
                            else -> "当前没有可用路线，请重试或返回更换起点。"
                        }
                    }
                    RoutePlanningOutcome.UnsupportedCoverage -> {
                        plans = emptyList()
                        message = "路线服务暂不支持当前地区；可重试或返回更换起点。"
                    }
                    RoutePlanningOutcome.NoRouteFound -> {
                        plans = emptyList()
                        message = "当前没有可行路线；可重试或返回更换起点。"
                    }
                    is RoutePlanningOutcome.Failure -> {
                        plans = emptyList()
                        message = "路线规划失败：${outcome.message}"
                    }
                    RoutePlanningOutcome.ServiceUnavailable -> {
                        plans = emptyList()
                        message = "路线规划服务尚未接入；外部服务要求已记录，可稍后重试。"
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                plans = emptyList()
                message = "路线规划失败：${error.message ?: "请稍后重试"}"
            } finally {
                if (planningJob == currentJob) isLoading = false
            }
        }
    }

    fun requestExit() {
        if (plans.isNotEmpty()) discardConfirmation = true else onCancel()
    }

    LaunchedEffect(origin, destination) { runPlanning() }
    BackHandler(enabled = true) { requestExit() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("单段路线规划") },
                navigationIcon = { TextButton(onClick = ::requestExit) { Text("返回") } },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (origin == null) {
                Text("没有收到 F001 选择的站点。")
            } else {
                Text("起点：${origin.stop.name}", style = MaterialTheme.typography.titleMedium)
                origin.stop.city.takeIf(String::isNotBlank)?.let { Text("城市：$it") }
                origin.stop.location?.let { Text("位置：${it.latitude}, ${it.longitude}") }
                origin.routeName?.let { Text("来源线路：$it") }
                origin.directionName?.let { Text("线路方向：$it") }
            }
            if (destination == null) {
                Text("当前没有路书目的地，请先创建路书并设置最终目的地。")
                Button(onClick = onCreateRoadbook) { Text("创建路书") }
            } else {
                Text("最终目的地：${destination.name}", style = MaterialTheme.typography.titleMedium)
                if (origin?.stop?.location == null) {
                    Text(
                        "所选站点缺少坐标，无法规划。请撤销并返回 F001 选择有位置数据的站点。",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (origin?.stop?.location == destination.location) {
                    Text(
                        "起点和终点位置相同，请返回 F001 更换公交站点。",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (isLoading) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator()
                        Text("正在规划公交路线…")
                    }
                }
                message?.let { text ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (repository.isDevelopmentData && plans.isNotEmpty()) {
                                MaterialTheme.colorScheme.tertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            },
                        ),
                    ) { Text(text, modifier = Modifier.padding(14.dp)) }
                }
                plans.forEachIndexed { index, plan ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedPlanId = plan.id },
                        colors = CardDefaults.cardColors(
                            containerColor = if (selectedPlanId == plan.id) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("候选路线 ${index + 1}", style = MaterialTheme.typography.titleMedium)
                            Text("预计 ${formatDuration(plan.totalDurationSeconds)}（估算）")
                            plan.walkingDistanceMeters?.let { Text("步行约 $it 米") }
                            plan.transferCount?.let { Text("换乘 $it 次") }
                            plan.fareMinorUnits?.let {
                                Text("票价约 ¥${String.format(java.util.Locale.ROOT, "%.2f", it / 100.0)}")
                            }
                            plan.dataSourceLabel?.let { Text("数据来源：$it") }
                            TextButton(onClick = {
                                expandedPlanId = if (expandedPlanId == plan.id) null else plan.id
                            }) {
                                Text(if (expandedPlanId == plan.id) "收起路线步骤" else "查看完整路线步骤")
                            }
                            if (expandedPlanId == plan.id) {
                                plan.steps.forEachIndexed { stepIndex, step ->
                                    Text("${stepIndex + 1}. ${step.title}")
                                    step.detail?.let { Text(it) }
                                }
                            }
                        }
                    }
                }
                if (plans.size > 1) Text("选择一条候选后，再完成本段。")
                Button(
                    enabled = !isLoading && plans.any { it.id == selectedPlanId && it.isValid },
                    onClick = {
                        plans.firstOrNull {
                        it.id == selectedPlanId &&
                            origin != null &&
                            RoutePlanningRequest(origin, destination).accepts(it)
                        }?.let(onConfirm)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("完成本段") }
                OutlinedButton(
                    enabled = !isLoading,
                    onClick = ::runPlanning,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("重新规划") }
            }
            OutlinedButton(onClick = ::requestExit, modifier = Modifier.fillMaxWidth()) {
                Text("撤销规划并返回")
            }
        }
    }

    if (discardConfirmation) {
        AlertDialog(
            onDismissRequest = { discardConfirmation = false },
            title = { Text("丢弃未确认路线？") },
            text = { Text("当前候选尚未加入路书，离开后会被丢弃。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        discardConfirmation = false
                        plans = emptyList()
                        selectedPlanId = null
                        onCancel()
                    },
                ) { Text("丢弃并返回") }
            },
            dismissButton = {
                TextButton(onClick = { discardConfirmation = false }) { Text("继续查看") }
            },
        )
    }
}
