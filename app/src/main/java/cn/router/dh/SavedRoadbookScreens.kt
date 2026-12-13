@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package cn.router.dh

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
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.unit.dp
import cn.router.dh.roadbook.Roadbook
import cn.router.dh.roadbook.RoadbookStatus
import cn.router.dh.roadbook.SavedRoadbookEntry
import cn.router.dh.roadbook.SavedRoadbookRepository
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun SavedRoadbooksScreen(
    repository: SavedRoadbookRepository,
    onBack: () -> Unit,
    onSelect: (SavedRoadbookEntry) -> Unit,
    onMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<SavedRoadbookEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var pendingDelete by remember { mutableStateOf<SavedRoadbookEntry?>(null) }
    var renameTarget by remember { mutableStateOf<Roadbook?>(null) }
    var renameText by rememberSaveable { mutableStateOf("") }
    var feedback by rememberSaveable { mutableStateOf<String?>(null) }

    suspend fun reload() {
        loading = true
        try {
            entries = repository.list()
        } catch (error: Exception) {
            feedback = "读取本机路书失败：${error.message ?: "请重试"}"
            onMessage(feedback.orEmpty())
        } finally {
            loading = false
        }
    }

    LaunchedEffect(repository) { reload() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("本机已保存路书") },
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
            Text("路书只保存在本机应用数据中，不会上传到 DHRouter 服务端。")
            feedback?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (loading) CircularProgressIndicator()
            if (!loading && entries.isEmpty()) Text("还没有保存的路书。")
            entries.forEach { entry ->
                when (entry) {
                    is SavedRoadbookEntry.Available -> {
                        val roadbook = entry.roadbook
                        Card {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(roadbook.name ?: roadbook.destination.name, style = MaterialTheme.typography.titleMedium)
                                Text("目的地：${roadbook.destination.name}")
                                Text("修改：${DateFormat.getDateTimeInstance().format(Date(roadbook.updatedAtEpochMillis))}")
                                Text(if (roadbook.status == RoadbookStatus.BUILDING) "构建中" else "已完成")
                                Text("${roadbook.confirmedPlans.size} 条独立方案")
                                if (roadbook.confirmedPlans.any { it.plan.isDevelopmentData }) {
                                    Text("含开发样例路线", color = MaterialTheme.colorScheme.tertiary)
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { onSelect(entry) }) { Text("查看概览") }
                                    OutlinedButton(
                                        onClick = {
                                            renameTarget = roadbook
                                            renameText = roadbook.name.orEmpty()
                                        },
                                    ) { Text("重命名") }
                                    TextButton(onClick = { pendingDelete = entry }) { Text("删除") }
                                }
                            }
                        }
                    }
                    is SavedRoadbookEntry.Corrupt -> {
                        Card {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text("无法读取的路书", style = MaterialTheme.typography.titleMedium)
                                Text("文件标识：${entry.id}")
                                Text("${entry.cause}；原文件已保留。")
                                TextButton(onClick = { pendingDelete = entry }) { Text("删除损坏文件") }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { entry ->
        val id = when (entry) {
            is SavedRoadbookEntry.Available -> entry.roadbook.id
            is SavedRoadbookEntry.Corrupt -> entry.id
        }
        val title = (entry as? SavedRoadbookEntry.Available)
            ?.roadbook?.name ?: "此路书文件"
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除路书？") },
            text = { Text("将从本机保存列表移除“$title”。此操作无法撤销。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            try {
                                repository.delete(id)
                                feedback = "已删除路书。"
                                onMessage(feedback.orEmpty())
                                reload()
                            } catch (error: Exception) {
                                feedback = "删除路书失败：${error.message ?: "请重试"}"
                                onMessage(feedback.orEmpty())
                            }
                        }
                        pendingDelete = null
                    },
                ) { Text("删除") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("取消") } },
        )
    }

    renameTarget?.let { roadbook ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("重命名路书") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("路书名称") },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(
                    enabled = renameText.isNotBlank(),
                    onClick = {
                        scope.launch {
                            try {
                                repository.rename(roadbook.id, renameText)
                                feedback = "路书名称已更新。"
                                onMessage(feedback.orEmpty())
                                reload()
                            } catch (error: Exception) {
                                feedback = "重命名失败：${error.message ?: "请重试"}"
                                onMessage(feedback.orEmpty())
                            }
                        }
                        renameTarget = null
                    },
                ) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("取消") } },
        )
    }
}

@Composable
fun SavedRoadbookOverviewScreen(
    entry: SavedRoadbookEntry?,
    repository: SavedRoadbookRepository,
    onBack: () -> Unit,
    onOpen: (Roadbook) -> Unit,
    onMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var current by remember(entry) { mutableStateOf(entry) }
    var confirmOpen by rememberSaveable { mutableStateOf(false) }
    var loading by rememberSaveable { mutableStateOf(false) }
    var feedback by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("路书概览") },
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
            feedback?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            when (val savedEntry = current) {
                is SavedRoadbookEntry.Available -> {
                    val roadbook = savedEntry.roadbook
                    Text(roadbook.name ?: roadbook.destination.name, style = MaterialTheme.typography.headlineSmall)
                    Text("最终目的地：${roadbook.destination.name}")
                    Text("状态：${if (roadbook.status == RoadbookStatus.BUILDING) "构建中" else "已完成"}")
                    Text("${roadbook.confirmedPlans.size} 条独立路线方案")
                    if (roadbook.confirmedPlans.any { it.plan.isDevelopmentData }) {
                        Text("含开发样例路线；不代表真实公交信息。", color = MaterialTheme.colorScheme.tertiary)
                    }
                    roadbook.confirmedPlans.sortedBy { it.order }.forEachIndexed { index, confirmed ->
                        Text("${index + 1}. ${confirmed.plan.origin.stop.name} → ${roadbook.destination.name} · ${formatDuration(confirmed.plan.totalDurationSeconds)}")
                    }
                    if (roadbook.status == RoadbookStatus.BUILDING) {
                        Text("打开后可继续编辑；修改内容需再次保存才会覆盖本机快照。")
                    } else {
                        Text("此路书已完成，打开后只读查看。")
                    }
                    Button(
                        enabled = !loading,
                        onClick = { confirmOpen = true },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("确认打开") }
                }
                is SavedRoadbookEntry.Corrupt -> {
                    Text("无法加载此路书", style = MaterialTheme.typography.headlineSmall)
                    Text("${savedEntry.cause}。文件仍保留在本机，可以返回保存列表后删除。")
                }
                null -> Text("没有选中的路书。")
            }
            if (loading) CircularProgressIndicator()
        }
    }

    if (confirmOpen) {
        val id = (current as? SavedRoadbookEntry.Available)?.roadbook?.id
        AlertDialog(
            onDismissRequest = { confirmOpen = false },
            title = { Text("打开此路书？") },
            text = { Text("将加载所选本机路书；构建中路书可继续编辑。") },
            confirmButton = {
                TextButton(
                    enabled = id != null && !loading,
                    onClick = {
                        val selectedId = id ?: return@TextButton
                        loading = true
                        confirmOpen = false
                        scope.launch {
                            try {
                                onOpen(repository.load(selectedId))
                            } catch (error: Exception) {
                                feedback = "打开路书失败：${error.message ?: "文件无法读取且已保留"}"
                                onMessage(feedback.orEmpty())
                            } finally {
                                loading = false
                            }
                        }
                    },
                ) { Text("打开") }
            },
            dismissButton = { TextButton(onClick = { confirmOpen = false }) { Text("取消") } },
        )
    }
}
