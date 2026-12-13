@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package cn.router.dh

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import cn.router.dh.roadbook.Roadbook
import cn.router.dh.roadbook.RoadbookDestination
import cn.router.dh.roadbook.RoadbookStatus
import cn.router.dh.transit.GeoPoint
import cn.router.dh.transit.TransitStopSelection
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    roadbook: Roadbook?,
    savedRoadbook: Roadbook?,
    isLoading: Boolean,
    message: String?,
    canCreate: Boolean,
    onDeleteDraft: () -> Unit,
    onCreate: () -> Unit,
    onContinue: () -> Unit,
    onExplore: () -> Unit,
    onOverview: () -> Unit,
    onSavedRoadbooks: () -> Unit,
    onDismissMessage: () -> Unit,
) {
    var confirmDraftDeletion by rememberSaveable { mutableStateOf(false) }
    Scaffold(topBar = { TopAppBar(title = { Text("DHRouter") }) }) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("公交路线手册", style = MaterialTheme.typography.headlineSmall)
            if (isLoading) Text("正在恢复未完成路书…")
            message?.let {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(it, modifier = Modifier.weight(1f))
                        TextButton(onClick = onDismissMessage) { Text("关闭") }
                    }
                }
            }
            roadbook?.let { current ->
                Card {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            current.name ?: "未命名路书",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text("最终目的地：${current.destination.name}")
                        Text("已确认方案：${current.confirmedPlans.size}")
                        Text(if (current.status == RoadbookStatus.BUILDING) "构建中" else "已完成")
                        Button(onClick = onContinue, modifier = Modifier.fillMaxWidth()) {
                            Text(if (current.status == RoadbookStatus.BUILDING) "继续构建" else "查看路书")
                        }
                        if (current.confirmedPlans.isNotEmpty()) {
                            OutlinedButton(onClick = onOverview, modifier = Modifier.fillMaxWidth()) {
                                Text("预览路书")
                            }
                        }
                        if (current.status == RoadbookStatus.BUILDING) {
                            TextButton(onClick = { confirmDraftDeletion = true }) {
                                Text("删除未完成草稿")
                            }
                        }
                    }
                }
            }
            Button(
                enabled = canCreate && !isLoading,
                onClick = onCreate,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("新建路书")
            }
            if (!canCreate) Text("首版一次构建一份路书；请先完成或移除当前草稿，再新建路书。")
            OutlinedButton(onClick = onExplore, modifier = Modifier.fillMaxWidth()) {
                Text("探索公交资源")
            }
            OutlinedButton(onClick = onSavedRoadbooks, modifier = Modifier.fillMaxWidth()) {
                Text("本机已保存路书")
            }
            savedRoadbook?.let {
                Text("最近打开：${it.name ?: it.destination.name}", style = MaterialTheme.typography.bodySmall)
            }
            Text(
                "公交数据和路线规划服务尚待调研接入；Debug 中的开发样例会明确标注。",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
    if (confirmDraftDeletion) {
        AlertDialog(
            onDismissRequest = { confirmDraftDeletion = false },
            title = { Text("删除未完成路书？") },
            text = { Text("草稿及其中已确认的方案会从本机移除。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDraftDeletion = false
                        onDeleteDraft()
                    },
                ) { Text("删除草稿") }
            },
            dismissButton = {
                TextButton(onClick = { confirmDraftDeletion = false }) { Text("取消") }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewRoadbookScreen(
    onCancel: () -> Unit,
    onCreate: (String?, RoadbookDestination) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf("") }
    var destinationName by rememberSaveable { mutableStateOf("") }
    var latitudeText by rememberSaveable { mutableStateOf("") }
    var longitudeText by rememberSaveable { mutableStateOf("") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("新建路书") },
                navigationIcon = { TextButton(onClick = onCancel) { Text("取消") } },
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
            Text("设置这份路书共用的最终目的地。地点搜索服务接入前，可直接输入目的地坐标。")
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("路书名称（可后补）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            )
            OutlinedTextField(
                value = destinationName,
                onValueChange = { destinationName = it },
                label = { Text("最终目的地名称") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = latitudeText,
                    onValueChange = { latitudeText = it },
                    label = { Text("纬度") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(
                    value = longitudeText,
                    onValueChange = { longitudeText = it },
                    label = { Text("经度") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
            Text("坐标使用十进制度；坐标系由后续选定的地点/路线服务调研确认。")
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = {
                    val label = destinationName.trim()
                    val latitude = latitudeText.toDoubleOrNull()
                    val longitude = longitudeText.toDoubleOrNull()
                    if (label.isBlank() || latitude == null || longitude == null) {
                        error = "请填写目的地名称及有效坐标。"
                    } else {
                        val destination = runCatching {
                            RoadbookDestination(label, GeoPoint(latitude, longitude))
                        }.getOrElse {
                            error = "纬度应为 -90 至 90，经度应为 -180 至 180。"
                            null
                        }
                        if (destination != null) onCreate(name.trim().ifBlank { null }, destination)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("创建并继续") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoadbookBuilderScreen(
    roadbook: Roadbook,
    isUnsaved: Boolean,
    onRoadbookChanged: (Roadbook) -> Unit,
    onExplore: () -> Unit,
    onOverview: () -> Unit,
    onSave: (String?) -> Unit,
    onHome: () -> Unit,
    message: String?,
    onDismissMessage: () -> Unit,
) {
    var pendingRemovalId by rememberSaveable { mutableStateOf<String?>(null) }
    var showSaveDialog by rememberSaveable { mutableStateOf(false) }
    var saveName by rememberSaveable(roadbook.id) { mutableStateOf(roadbook.name.orEmpty()) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("路书构建") },
                navigationIcon = { TextButton(onClick = onHome) { Text("返回") } },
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
            Text(roadbook.name ?: "未命名路书", style = MaterialTheme.typography.headlineSmall)
            Text("最终目的地：${roadbook.destination.name}")
            Text("状态：${if (roadbook.status == RoadbookStatus.BUILDING) "构建中" else "已完成"}")
            Text("独立路线方案：${roadbook.confirmedPlans.size} 条；每条路线均单独前往同一目的地。")
            if (isUnsaved) Text("此路书有未保存修改。", color = MaterialTheme.colorScheme.error)
            message?.let {
                Card {
                    Row(Modifier.fillMaxWidth().padding(8.dp)) {
                        Text(it, Modifier.weight(1f))
                        TextButton(onClick = onDismissMessage) { Text("关闭") }
                    }
                }
            }

            if (roadbook.status == RoadbookStatus.BUILDING) {
                Button(onClick = onExplore, modifier = Modifier.fillMaxWidth()) {
                    Text("添加路线方案：选择公交站点")
                }
            }
            OutlinedButton(onClick = onOverview, modifier = Modifier.fillMaxWidth()) {
                Text("查看路书预览")
            }
            OutlinedButton(onClick = { showSaveDialog = true }, modifier = Modifier.fillMaxWidth()) {
                Text(if (isUnsaved) "保存修改到本机" else "保存到本机")
            }

            roadbook.confirmedPlans.sortedBy { it.order }.forEachIndexed { index, confirmed ->
                Card {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("方案 ${index + 1}", style = MaterialTheme.typography.titleMedium)
                        Text("${confirmed.plan.origin.stop.name} → ${roadbook.destination.name}")
                        Text("预计 ${formatDuration(confirmed.plan.totalDurationSeconds)}（估算）")
                        if (confirmed.plan.isDevelopmentData) {
                            Text(
                                "开发样例路线 · 不代表真实公共交通信息",
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                        if (roadbook.status == RoadbookStatus.BUILDING) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(
                                    enabled = index > 0,
                                    onClick = {
                                        val ids = roadbook.confirmedPlans.sortedBy { it.order }
                                            .map { it.id }.toMutableList()
                                        ids.add(index - 1, ids.removeAt(index))
                                        onRoadbookChanged(
                                            roadbook.reorderPlans(ids, System.currentTimeMillis()),
                                        )
                                    },
                                ) { Text("上移") }
                                TextButton(
                                    enabled = index < roadbook.confirmedPlans.size - 1,
                                    onClick = {
                                        val ids = roadbook.confirmedPlans.sortedBy { it.order }
                                            .map { it.id }.toMutableList()
                                        ids.add(index + 1, ids.removeAt(index))
                                        onRoadbookChanged(
                                            roadbook.reorderPlans(ids, System.currentTimeMillis()),
                                        )
                                    },
                                ) { Text("下移") }
                                TextButton(onClick = { pendingRemovalId = confirmed.id }) { Text("删除") }
                            }
                        }
                    }
                }
            }

            if (roadbook.status == RoadbookStatus.BUILDING) {
                Button(
                    enabled = roadbook.confirmedPlans.isNotEmpty(),
                    onClick = {
                        onRoadbookChanged(roadbook.complete(System.currentTimeMillis()))
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("完成路书") }
                if (roadbook.confirmedPlans.isEmpty()) {
                    Text("至少确认一条有效路线后才能完成路书。")
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            title = { Text("保存路书") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("路书将保存在本机应用数据中。名称留空时自动使用目的地和日期。")
                    OutlinedTextField(
                        value = saveName,
                        onValueChange = { saveName = it },
                        label = { Text("路书名称") },
                        singleLine = true,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showSaveDialog = false
                        onSave(saveName.trim().ifBlank { null })
                    },
                ) { Text("保存") }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) { Text("取消") }
            },
        )
    }

    pendingRemovalId?.let { id ->
        AlertDialog(
            onDismissRequest = { pendingRemovalId = null },
            title = { Text("删除路线方案？") },
            text = { Text("删除后不会重新规划其他方案。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRoadbookChanged(roadbook.removePlan(id, System.currentTimeMillis()))
                        pendingRemovalId = null
                    },
                ) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemovalId = null }) { Text("取消") }
            },
        )
    }
}

@Composable
fun RoadbookOverviewScreen(roadbook: Roadbook, onBack: () -> Unit) {
    var expandedId by remember(roadbook.id) {
        mutableStateOf(roadbook.confirmedPlans.minByOrNull { it.order }?.id)
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("路书预览") },
                navigationIcon = { TextButton(onClick = onBack) { Text("返回") } },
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
            Text(roadbook.name ?: "未命名路书", style = MaterialTheme.typography.headlineSmall)
            Text("最终目的地：${roadbook.destination.name}")
            Text("${roadbook.confirmedPlans.size} 条独立路线方案")
            Text(if (roadbook.status == RoadbookStatus.BUILDING) "构建中" else "已完成")
            if (roadbook.confirmedPlans.isEmpty()) {
                Text("当前路书还没有已确认方案。返回构建页面后，可进入 F001 添加方案。")
            }
            roadbook.confirmedPlans.sortedBy { it.order }.forEachIndexed { index, confirmed ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            expandedId = if (expandedId == confirmed.id) null else confirmed.id
                        },
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("方案 ${index + 1} · ${confirmed.plan.origin.stop.name}", style = MaterialTheme.typography.titleMedium)
                        Text("前往：${roadbook.destination.name}")
                        Text("预计 ${formatDuration(confirmed.plan.totalDurationSeconds)}（估算）")
                        if (confirmed.plan.isDevelopmentData) {
                            Text(
                                "开发样例路线 · 不代表真实公共交通信息",
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                        if (expandedId == confirmed.id) {
                            confirmed.plan.steps.forEachIndexed { stepIndex, step ->
                                Text("${stepIndex + 1}. ${step.title}")
                                step.detail?.takeIf(String::isNotBlank)?.let { Text(it) }
                                step.lineName?.let { Text("线路：$it") }
                                when {
                                    step.fromStop != null && step.toStop != null ->
                                        Text("${step.fromStop} → ${step.toStop}")
                                    step.fromStop != null -> Text("起点站：${step.fromStop}")
                                    step.toStop != null -> Text("站点：${step.toStop}")
                                }
                                step.distanceMeters?.let { Text("距离：${it} 米") }
                                step.durationSeconds?.let { Text("用时：${formatDuration(it)}") }
                            }
                            confirmed.plan.walkingDistanceMeters?.let { Text("步行约 ${it} 米") }
                            confirmed.plan.transferCount?.let { Text("换乘 $it 次") }
                            confirmed.plan.fareMinorUnits?.let {
                                Text("票价 ¥${String.format(Locale.ROOT, "%.2f", it / 100.0)}")
                            }
                            confirmed.plan.dataSourceLabel?.let { Text("数据来源：$it") }
                            if (confirmed.plan.steps.isEmpty()) Text("路线步骤：信息不可用")
                            if (confirmed.plan.steps.none {
                                    it.lineName != null || it.fromStop != null || it.toStop != null
                                }
                            ) Text("线路及站点信息不可用")
                            confirmed.plan.dataUpdatedAtEpochMillis?.let {
                                Text("数据更新时间：${java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it))}")
                            }
                        } else {
                            Text("点按展开路线步骤")
                        }
                    }
                }
            }
            Text("各方案均独立前往同一目的地，预计耗时不相加。")
        }
    }
}

fun formatDuration(durationSeconds: Int): String {
    val totalMinutes = ((durationSeconds.coerceAtLeast(0) + 59) / 60).coerceAtLeast(1)
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return if (hours == 0) "$minutes 分钟" else "$hours 小时 $minutes 分钟"
}
