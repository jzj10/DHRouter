@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package cn.router.dh

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.router.dh.roadbook.AtomicDraftRoadbookRepository
import cn.router.dh.roadbook.AtomicSavedRoadbookRepository
import cn.router.dh.roadbook.DraftRoadbookRepository
import cn.router.dh.roadbook.Roadbook
import cn.router.dh.roadbook.RoadbookDestination
import cn.router.dh.roadbook.RoadbookStatus
import cn.router.dh.roadbook.RoutePlanningRepository
import cn.router.dh.roadbook.SavedRoadbookEntry
import cn.router.dh.roadbook.SavedRoadbookRepository
import cn.router.dh.transit.F001Screen
import cn.router.dh.transit.PlaceDiscoveryRepository
import cn.router.dh.transit.TransitDataRepository
import cn.router.dh.transit.TransitStopSelection
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

private enum class AppPage {
    HOME,
    NEW_ROADBOOK,
    TRANSIT_EXPLORER,
    ROUTE_PLANNER,
    ROADBOOK_BUILDER,
    ROADBOOK_OVERVIEW,
    SAVED_ROADBOOKS,
    SAVED_ROADBOOK_OVERVIEW,
}

@Composable
fun RoadbookApp(
    context: Context,
    transitRepository: TransitDataRepository,
    routePlanningRepository: RoutePlanningRepository,
    placeDiscoveryRepository: PlaceDiscoveryRepository,
) {
    val draftRepository: DraftRoadbookRepository = remember(context) {
        AtomicDraftRoadbookRepository(context)
    }
    val savedRepository: SavedRoadbookRepository = remember(context) {
        AtomicSavedRoadbookRepository(context)
    }
    val draftPersistenceMutex = remember { Mutex() }
    val scope = rememberCoroutineScope()
    var page by rememberSaveable { mutableStateOf(AppPage.HOME) }
    var currentRoadbook by remember { mutableStateOf<Roadbook?>(null) }
    var savedSnapshot by remember { mutableStateOf<Roadbook?>(null) }
    var selectedOrigin by remember { mutableStateOf<TransitStopSelection?>(null) }
    var selectedSavedEntry by remember { mutableStateOf<SavedRoadbookEntry?>(null) }
    var createRoadbookFromPlanner by rememberSaveable { mutableStateOf(false) }
    var transitExplorerEntry by rememberSaveable { mutableIntStateOf(0) }
    var isLoadingDraft by remember { mutableStateOf(true) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(draftRepository) {
        runCatching { draftRepository.load() }
            .onSuccess { currentRoadbook = it }
            .onFailure { message = "恢复未完成路书失败：${it.message ?: "数据可能已损坏"}" }
        isLoadingDraft = false
    }

    fun updateRoadbook(updated: Roadbook) {
        currentRoadbook = updated
        scope.launch {
            draftPersistenceMutex.withLock {
                if (currentRoadbook != updated) return@withLock
                runCatching {
                    if (updated.status == RoadbookStatus.BUILDING) {
                        draftRepository.save(updated)
                    } else {
                        draftRepository.clear()
                    }
                }.onFailure {
                    message = if (updated.status == RoadbookStatus.BUILDING) {
                        "保存临时草稿失败：${it.message ?: "请检查设备存储空间"}"
                    } else {
                        "清理临时草稿失败：${it.message ?: "请稍后重试"}"
                    }
                }
            }
        }
    }

    fun openTransitExplorer() {
        transitExplorerEntry += 1
        page = AppPage.TRANSIT_EXPLORER
    }

    fun returnFromPlanner() {
        selectedOrigin = null
        page = AppPage.TRANSIT_EXPLORER
    }

    BackHandler(enabled = page != AppPage.HOME && page != AppPage.ROUTE_PLANNER) {
        page = when (page) {
            AppPage.TRANSIT_EXPLORER,
            AppPage.SAVED_ROADBOOKS,
            -> AppPage.HOME
            AppPage.NEW_ROADBOOK -> if (createRoadbookFromPlanner) {
                createRoadbookFromPlanner = false
                AppPage.ROUTE_PLANNER
            } else {
                AppPage.HOME
            }
            AppPage.ROADBOOK_BUILDER,
            AppPage.ROADBOOK_OVERVIEW,
            -> AppPage.HOME
            AppPage.SAVED_ROADBOOK_OVERVIEW -> AppPage.SAVED_ROADBOOKS
            AppPage.HOME, AppPage.ROUTE_PLANNER -> AppPage.HOME
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (page == AppPage.TRANSIT_EXPLORER || page == AppPage.ROUTE_PLANNER) {
            F001Screen(
                context = context,
                repository = transitRepository,
                placeDiscoveryRepository = placeDiscoveryRepository,
                refreshToken = transitExplorerEntry,
                onStopSelected = { origin ->
                    selectedOrigin = origin
                    page = AppPage.ROUTE_PLANNER
                },
                modifier = Modifier.fillMaxSize(),
                onNavigateBack = { page = AppPage.HOME },
            )
        }

        when (page) {
            AppPage.HOME -> HomeScreen(
                roadbook = currentRoadbook,
                savedRoadbook = savedSnapshot,
                isLoading = isLoadingDraft,
                message = message,
                onCreate = { page = AppPage.NEW_ROADBOOK },
                canCreate = currentRoadbook?.status != RoadbookStatus.BUILDING,
                onDeleteDraft = {
                    val deletedDraft = currentRoadbook
                    currentRoadbook = null
                    savedSnapshot = null
                    scope.launch {
                        draftPersistenceMutex.withLock {
                            runCatching { draftRepository.clear() }
                                .onSuccess { message = "未完成草稿已删除。" }
                                .onFailure {
                                    if (currentRoadbook == null) currentRoadbook = deletedDraft
                                    message = "删除临时草稿失败：${it.message ?: "请重试"}"
                                }
                            }
                    }
                },
                onContinue = { page = AppPage.ROADBOOK_BUILDER },
                onExplore = ::openTransitExplorer,
                onOverview = { page = AppPage.ROADBOOK_OVERVIEW },
                onSavedRoadbooks = { page = AppPage.SAVED_ROADBOOKS },
                onDismissMessage = { message = null },
            )

            AppPage.NEW_ROADBOOK -> NewRoadbookScreen(
                onCancel = {
                    page = if (createRoadbookFromPlanner) {
                        createRoadbookFromPlanner = false
                        AppPage.ROUTE_PLANNER
                    } else {
                        AppPage.HOME
                    }
                },
                onCreate = { name, destination ->
                    val now = System.currentTimeMillis()
                    val draft = Roadbook.newDraft(
                        id = UUID.randomUUID().toString(),
                        name = name,
                        destination = destination,
                        nowEpochMillis = now,
                    )
                    savedSnapshot = null
                    updateRoadbook(draft)
                    page = if (createRoadbookFromPlanner) {
                        createRoadbookFromPlanner = false
                        AppPage.ROUTE_PLANNER
                    } else {
                        AppPage.ROADBOOK_BUILDER
                    }
                },
            )

            AppPage.TRANSIT_EXPLORER -> Unit

            AppPage.ROUTE_PLANNER -> RoutePlanningScreen(
                origin = selectedOrigin,
                destination = currentRoadbook?.destination,
                repository = routePlanningRepository,
                onCancel = ::returnFromPlanner,
                onConfirm = { plan ->
                    val roadbook = currentRoadbook
                    if (roadbook == null) {
                        message = "请先创建路书并设置最终目的地。"
                        page = AppPage.HOME
                    } else {
                        val updated = roadbook.appendConfirmedPlan(
                            confirmedPlanId = UUID.randomUUID().toString(),
                            plan = plan,
                            nowEpochMillis = System.currentTimeMillis(),
                        )
                        currentRoadbook = updated
                        scope.launch {
                            draftPersistenceMutex.withLock {
                                runCatching { draftRepository.save(updated) }
                                    .onFailure {
                                        message = "路线已加入当前路书，但临时草稿未能写入：${it.message ?: "请立即重试保存"}"
                                    }
                            }
                            selectedOrigin = null
                            page = AppPage.ROADBOOK_BUILDER
                        }
                    }
                },
                onCreateRoadbook = {
                    createRoadbookFromPlanner = true
                    page = AppPage.NEW_ROADBOOK
                },
            )

            AppPage.ROADBOOK_BUILDER -> currentRoadbook?.let { roadbook ->
                RoadbookBuilderScreen(
                    roadbook = roadbook,
                    isUnsaved = savedSnapshot != null && savedSnapshot != roadbook,
                    onRoadbookChanged = ::updateRoadbook,
                    onExplore = ::openTransitExplorer,
                    onOverview = { page = AppPage.ROADBOOK_OVERVIEW },
                    onSave = { name ->
                        currentRoadbook?.let { current ->
                            val snapshot = current.rename(name, System.currentTimeMillis())
                            scope.launch {
                                runCatching { savedRepository.save(snapshot) }
                                    .onSuccess { saved ->
                                        savedSnapshot = saved
                                        if (currentRoadbook == current) currentRoadbook = saved
                                        if (saved.status == RoadbookStatus.BUILDING) {
                                            draftPersistenceMutex.withLock {
                                                if (currentRoadbook == saved) draftRepository.save(saved)
                                            }
                                        }
                                        message = "路书已保存到本机。"
                                    }
                                    .onFailure { message = "保存路书失败：${it.message ?: "请重试"}" }
                            }
                        }
                    },
                    onHome = { page = AppPage.HOME },
                    message = message,
                    onDismissMessage = { message = null },
                )
            } ?: EmptyRoadbookState(
                message = "当前没有构建中的路书。",
                onBack = { page = AppPage.HOME },
            )

            AppPage.ROADBOOK_OVERVIEW -> currentRoadbook?.let { roadbook ->
                RoadbookOverviewScreen(roadbook, onBack = { page = AppPage.ROADBOOK_BUILDER })
            } ?: EmptyRoadbookState("没有可查看的路书。") { page = AppPage.HOME }

            AppPage.SAVED_ROADBOOKS -> SavedRoadbooksScreen(
                repository = savedRepository,
                onBack = { page = AppPage.HOME },
                onSelect = { entry ->
                    selectedSavedEntry = entry
                    page = AppPage.SAVED_ROADBOOK_OVERVIEW
                },
                onMessage = { message = it },
            )

            AppPage.SAVED_ROADBOOK_OVERVIEW -> SavedRoadbookOverviewScreen(
                entry = selectedSavedEntry,
                repository = savedRepository,
                onBack = { page = AppPage.SAVED_ROADBOOKS },
                onOpen = { roadbook ->
                    val conflictingDraft = currentRoadbook?.takeIf {
                        it.status == RoadbookStatus.BUILDING &&
                            it.id != roadbook.id
                    }
                    if (conflictingDraft != null) {
                        message = "当前有未完成路书。为避免覆盖草稿，请先完成或删除当前草稿，再打开已保存路书。"
                        page = AppPage.HOME
                    } else {
                        savedSnapshot = roadbook
                        currentRoadbook = roadbook
                        if (roadbook.status == RoadbookStatus.BUILDING) {
                            scope.launch {
                                draftPersistenceMutex.withLock {
                                    runCatching { draftRepository.save(roadbook) }
                                        .onFailure { message = "恢复路书到构建状态失败：${it.message ?: "请重试"}" }
                                }
                            }
                            page = AppPage.ROADBOOK_BUILDER
                        } else {
                            page = AppPage.ROADBOOK_OVERVIEW
                        }
                    }
                },
                onMessage = { message = it },
            )
        }
    }
}

@Composable
private fun EmptyRoadbookState(message: String, onBack: () -> Unit) {
    androidx.compose.material3.Scaffold(
        topBar = {
            androidx.compose.material3.TopAppBar(
                title = { androidx.compose.material3.Text("路书") },
                navigationIcon = {
                    androidx.compose.material3.TextButton(onClick = onBack) {
                        androidx.compose.material3.Text("返回")
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding).padding(20.dp),
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.material3.Text(message)
        }
    }
}
