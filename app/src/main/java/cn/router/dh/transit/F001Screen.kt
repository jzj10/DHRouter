package cn.router.dh.transit

import android.content.Context
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun F001Screen(
    context: Context,
    repository: TransitDataRepository,
    onStopSelected: (TransitStopSelection) -> Unit,
    modifier: Modifier = Modifier,
    placeDiscoveryRepository: PlaceDiscoveryRepository = UnavailablePlaceDiscoveryRepository(),
    refreshToken: Int = 0,
    onNavigateBack: (() -> Unit)? = null,
) {
    val stateStore = remember(context) { F001StateStore(context) }
    val scope = rememberCoroutineScope()

    var center by remember { mutableStateOf(stateStore.readCenter()) }
    var latitudeText by rememberSaveable {
        mutableStateOf(center?.location?.latitude?.toString().orEmpty())
    }
    var longitudeText by rememberSaveable {
        mutableStateOf(center?.location?.longitude?.toString().orEmpty())
    }
    var centerLabel by rememberSaveable { mutableStateOf(center?.label.orEmpty()) }
    var radiusText by rememberSaveable { mutableStateOf(stateStore.readRadiusKm().toString()) }
    var radiusKm by rememberSaveable { mutableIntStateOf(stateStore.readRadiusKm()) }
    var selectedFilter by rememberSaveable { mutableStateOf(stateStore.readFilter()) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<TransitSearchResults?>(null) }
    var resultsAreStale by remember { mutableStateOf(false) }
    var isSearching by remember { mutableStateOf(false) }
    var isLocating by remember { mutableStateOf(false) }
    var placeQuery by rememberSaveable { mutableStateOf("") }
    var isSearchingPlaces by remember { mutableStateOf(false) }
    var placeCandidates by remember { mutableStateOf<List<PlaceCandidate>>(emptyList()) }
    var selectedStop by remember { mutableStateOf<TransitStopSelection?>(null) }
    var selectedRoute by remember { mutableStateOf<NearbyRoute?>(null) }
    var visibleResultLimit by rememberSaveable { mutableIntStateOf(50) }
    val parsedRadius = radiusText.toIntOrNull()
    val screenScrollState = rememberScrollState()
    val hasValidRadius = parsedRadius != null &&
        parsedRadius in TransitSearchQuery.MIN_RADIUS_KM..TransitSearchQuery.MAX_RADIUS_KM

    suspend fun runSearch(query: TransitSearchQuery) {
        isSearching = true
        if (results != null) resultsAreStale = true
        message = "正在搜索公交资源…"
        try {
            when (val outcome = repository.search(query)) {
                TransitSearchOutcome.DataSourceUnavailable ->
                    message = "当前没有可用的公交数据源。"
                is TransitSearchOutcome.Failure ->
                    message = "公交搜索失败：${outcome.message}"
                is TransitSearchOutcome.UnsupportedCoverage ->
                    message = outcome.regionLabel?.let { "$it 的公交数据覆盖尚未核实。" }
                        ?: "当前地区的数据覆盖尚未核实。"
                is TransitSearchOutcome.Success -> {
                    results = outcome.results
                    resultsAreStale = false
                    visibleResultLimit = 50
                    message = when {
                        outcome.results.isEmpty && repository.isDevelopmentData ->
                            "当前没有样例资源；此数据不代表真实地区覆盖情况。"
                        outcome.results.isEmpty && !outcome.results.hasCompleteCoverage ->
                            "当前范围未找到资源，但地区覆盖不完整，不能据此判断暂无公交。"
                        outcome.results.isEmpty -> "当前范围暂无公交资源，建议扩大半径或更换搜索中心。"
                        !outcome.results.hasCompleteCoverage && repository.isDevelopmentData ->
                            "已找到样例结果；数据覆盖不完整，不能用于判断真实公交资源。"
                        !outcome.results.hasCompleteCoverage ->
                            "已找到部分结果；当前地区数据覆盖不完整，结果可能有遗漏。"
                        else -> null
                    }
                }
            }
        } catch (error: Exception) {
            message = "公交搜索失败：${error.message ?: "请稍后重试"}"
        } finally {
            isSearching = false
        }
    }

    fun applySearchCenter(selected: SearchCenter) {
        val isFirstCenter = center == null
        center = selected
        centerLabel = selected.label
        latitudeText = selected.location.latitude.toString()
        longitudeText = selected.location.longitude.toString()
        stateStore.saveCenter(selected)
        if (isFirstCenter) {
            val initialRadius = parsedRadius
            if (initialRadius != null &&
                initialRadius in TransitSearchQuery.MIN_RADIUS_KM..TransitSearchQuery.MAX_RADIUS_KM
            ) {
                radiusKm = initialRadius
                stateStore.saveRadiusKm(initialRadius)
                scope.launch { runSearch(TransitSearchQuery(selected, initialRadius)) }
            } else {
                message = "搜索中心已保存，请先输入 1–10 公里的整数搜索半径。"
            }
        } else {
            message = "搜索中心已更新，请点击“重新搜索”。"
        }
    }

    fun requestCurrentLocation() {
        scope.launch {
            isLocating = true
            message = "正在获取当前位置…"
            try {
                when (val result = CurrentLocationProvider(context).locate()) {
                    is CurrentLocationResult.Located -> applySearchCenter(
                        SearchCenter(
                            label = "当前位置",
                            location = GeoPoint(
                                result.location.latitude,
                                result.location.longitude,
                            ),
                        ),
                    )
                    CurrentLocationResult.ProvidersDisabled ->
                        message = "系统定位已关闭，请开启定位服务或手动输入坐标。"
                    CurrentLocationResult.TimedOut ->
                        message = "获取当前位置超时，请检查定位设置后重试。"
                    CurrentLocationResult.Failed ->
                        message = "无法获取当前位置，请检查定位权限和系统设置。"
                }
            } catch (_: SecurityException) {
                message = "定位权限未授予，可手动输入地点坐标。"
            } catch (_: Exception) {
                message = "获取当前位置失败，请稍后重试或手动输入地点坐标。"
            } finally {
                isLocating = false
            }
        }
    }

    fun searchPlaces() {
        val query = placeQuery.trim()
        if (query.isBlank()) {
            message = "请输入地点名称后搜索。"
            return
        }
        scope.launch {
            isSearchingPlaces = true
            placeCandidates = emptyList()
            message = "正在搜索地点…"
            try {
                when (val outcome = placeDiscoveryRepository.search(query)) {
                    PlaceSearchOutcome.ServiceUnavailable ->
                        message = "地点搜索服务尚未接入；可使用当前位置或手动输入坐标。"
                    PlaceSearchOutcome.NoResults -> message = "没有找到匹配地点，请调整关键词或手动输入坐标。"
                    is PlaceSearchOutcome.Failure -> message = "地点搜索失败：${outcome.message}"
                    is PlaceSearchOutcome.Success -> {
                        placeCandidates = outcome.candidates.take(20)
                        message = if (placeCandidates.isEmpty()) {
                            "没有找到匹配地点，请调整关键词或手动输入坐标。"
                        } else {
                            "请选择一个地点作为搜索中心。候选的小地图预览需地图服务接入后提供。"
                        }
                    }
                }
            } catch (error: Exception) {
                message = "地点搜索失败：${error.message ?: "请稍后重试"}"
            } finally {
                isSearchingPlaces = false
            }
        }
    }

    fun pickMapCenter() {
        scope.launch {
            message = "正在打开地图选点…"
            try {
                when (val outcome = placeDiscoveryRepository.pickMapCenter()) {
                    MapCenterPickOutcome.ServiceUnavailable ->
                        message = "地图选点服务尚未接入；可使用当前位置或手动输入坐标。"
                    MapCenterPickOutcome.Cancelled -> message = "已取消地图选点。"
                    is MapCenterPickOutcome.Failure -> message = "地图选点失败：${outcome.message}"
                    is MapCenterPickOutcome.Selected -> applySearchCenter(outcome.center)
                }
            } catch (error: Exception) {
                message = "地图选点失败：${error.message ?: "请稍后重试"}"
            }
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { permissions ->
        if (permissions.values.any { it }) {
            requestCurrentLocation()
        } else {
            message = "定位权限未授予，可手动输入地点坐标。"
        }
    }

    val filteredStops = results?.stops.orEmpty().let { nearbyStops ->
        if (selectedFilter == TransitFilter.ROUTES) emptyList() else nearbyStops
    }
    val filteredRoutes = results?.routes.orEmpty().let { nearbyRoutes ->
        if (selectedFilter == TransitFilter.STOPS) emptyList() else nearbyRoutes
    }
    val displayedStops = filteredStops.take(visibleResultLimit)
    val displayedRouteLimit = (visibleResultLimit - displayedStops.size).coerceAtLeast(0)
    val displayedRoutes = filteredRoutes.take(displayedRouteLimit)
    val totalFilteredResultCount = filteredStops.size + filteredRoutes.size
    val latestVisibleResultLimit by rememberUpdatedState(visibleResultLimit)

    LaunchedEffect(screenScrollState, results, selectedFilter, totalFilteredResultCount) {
        snapshotFlow {
            screenScrollState.maxValue > 0 &&
                screenScrollState.value >= screenScrollState.maxValue - 1
        }
            .distinctUntilChanged()
            .collect { reachedBottom ->
                if (reachedBottom && latestVisibleResultLimit < totalFilteredResultCount) {
                    visibleResultLimit += 50
                }
            }
    }

    LaunchedEffect(refreshToken) {
        center?.let { restoredCenter ->
            runSearch(TransitSearchQuery(restoredCenter, radiusKm))
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = { Text("公交资源探索") },
                navigationIcon = {
                    if (onNavigateBack != null) {
                        TextButton(onClick = onNavigateBack) {
                            Text("返回")
                        }
                    }
                },
            )
        },
    ) { contentPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .verticalScroll(screenScrollState)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "寻找附近的公交站点和线路",
                style = MaterialTheme.typography.headlineSmall,
            )

            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                ),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        if (repository.isDevelopmentData) "开发样例数据" else repository.displayName,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        if (repository.isDevelopmentData) {
                            "当前显示的是虚构样例，仅用于开发和交互验证，不代表真实站点、线路或地区覆盖。"
                        } else {
                            "全国静态公交数据的许可与质量核验尚未完成，因此暂不显示公交结果。"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            if (repository.isDevelopmentData && center == null && repository.demonstrationCenter != null) {
                Button(
                    onClick = {
                        val demoCenter = requireNotNull(repository.demonstrationCenter)
                        center = demoCenter
                        centerLabel = demoCenter.label
                        latitudeText = demoCenter.location.latitude.toString()
                        longitudeText = demoCenter.location.longitude.toString()
                        stateStore.saveCenter(demoCenter)
                        scope.launch {
                            runSearch(TransitSearchQuery(demoCenter, radiusKm))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("载入演示搜索中心并搜索")
                }
            }

            Text("搜索中心", style = MaterialTheme.typography.titleMedium)
            Button(
                enabled = !isLocating && !isSearching,
                onClick = {
                    val hasLocationPermission = listOf(
                        Manifest.permission.ACCESS_COARSE_LOCATION,
                        Manifest.permission.ACCESS_FINE_LOCATION,
                    ).any { permission ->
                        ContextCompat.checkSelfPermission(context, permission) ==
                            PackageManager.PERMISSION_GRANTED
                    }
                    if (hasLocationPermission) {
                        requestCurrentLocation()
                    } else {
                        locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_COARSE_LOCATION,
                                Manifest.permission.ACCESS_FINE_LOCATION,
                            ),
                        )
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (isLocating) "正在定位…" else "定位当前位置")
            }
            OutlinedTextField(
                value = placeQuery,
                onValueChange = { placeQuery = it },
                label = { Text("搜索地点") },
                placeholder = { Text("输入地点名称或详细地址") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { searchPlaces() }),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !isSearchingPlaces,
                    onClick = ::searchPlaces,
                    modifier = Modifier.weight(1f),
                ) { Text(if (isSearchingPlaces) "正在搜索地点…" else "搜索地点") }
                Button(onClick = ::pickMapCenter, modifier = Modifier.weight(1f)) {
                    Text("地图选点")
                }
            }
            placeCandidates.forEach { candidate ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            applySearchCenter(candidate.searchCenter)
                            placeCandidates = emptyList()
                        },
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(candidate.name, style = MaterialTheme.typography.titleMedium)
                        Text(candidate.address)
                        candidate.administrativeArea?.takeIf(String::isNotBlank)?.let { Text(it) }
                        Text("坐标：${candidate.location.latitude}, ${candidate.location.longitude}")
                        Text("地图预览暂不可用", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            OutlinedTextField(
                value = centerLabel,
                onValueChange = { centerLabel = it },
                label = { Text("地点名称") },
                placeholder = { Text("例如：人民广场") },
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
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Next,
                    ),
                )
                OutlinedTextField(
                    value = longitudeText,
                    onValueChange = { longitudeText = it },
                    label = { Text("经度") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done,
                    ),
                )
            }
            Button(
                onClick = {
                    val latitude = latitudeText.toDoubleOrNull()
                    val longitude = longitudeText.toDoubleOrNull()
                    val label = centerLabel.trim()
                    if (latitude == null || longitude == null || label.isEmpty()) {
                        message = "请填写地点名称和有效的经纬度。"
                    } else {
                        val selected = runCatching {
                            SearchCenter(label, GeoPoint(latitude, longitude))
                        }.getOrElse {
                            message = "纬度应为 -90 至 90，经度应为 -180 至 180。"
                            null
                        }
                        if (selected != null) {
                            applySearchCenter(selected)
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (center == null) "设置搜索中心" else "更新搜索中心")
            }

            Text("搜索半径", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = radiusText,
                onValueChange = { input ->
                    if (input.isEmpty() || input.all(Char::isDigit)) {
                        radiusText = input
                    }
                },
                label = { Text("公里") },
                supportingText = { Text("输入整数，范围 1–10 公里") },
                isError = radiusText.isNotEmpty() && !hasValidRadius,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        val entered = radiusText.toLongOrNull()
                        if (entered == null) {
                            message = "请输入 1–10 公里的整数搜索半径。"
                        } else {
                            radiusKm = entered.coerceIn(
                                TransitSearchQuery.MIN_RADIUS_KM.toLong(),
                                TransitSearchQuery.MAX_RADIUS_KM.toLong(),
                            ).toInt()
                            radiusText = radiusKm.toString()
                            stateStore.saveRadiusKm(radiusKm)
                            if (entered != radiusKm.toLong()) {
                                message = "搜索半径允许范围为 1–10 公里，已自动调整。"
                            }
                        }
                    },
                ),
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = selectedFilter == TransitFilter.ALL,
                    onClick = {
                        selectedFilter = TransitFilter.ALL
                        visibleResultLimit = 50
                        stateStore.saveFilter(selectedFilter)
                    },
                    label = { Text("全部") },
                )
                FilterChip(
                    selected = selectedFilter == TransitFilter.STOPS,
                    onClick = {
                        selectedFilter = TransitFilter.STOPS
                        visibleResultLimit = 50
                        stateStore.saveFilter(selectedFilter)
                    },
                    label = { Text("公交站点") },
                )
                FilterChip(
                    selected = selectedFilter == TransitFilter.ROUTES,
                    onClick = {
                        selectedFilter = TransitFilter.ROUTES
                        visibleResultLimit = 50
                        stateStore.saveFilter(selectedFilter)
                    },
                    label = { Text("公交线路") },
                )
            }

            Button(
                enabled = center != null && hasValidRadius && !isSearching,
                onClick = {
                    radiusKm = requireNotNull(parsedRadius)
                    radiusText = radiusKm.toString()
                    stateStore.saveRadiusKm(radiusKm)
                    val query = center?.let { TransitSearchQuery(it, radiusKm) } ?: return@Button
                    scope.launch {
                        runSearch(query)
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    when {
                        isSearching -> "正在搜索…"
                        center != null -> "重新搜索"
                        else -> "搜索公交资源"
                    },
                )
            }

            message?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            center?.let { Text("当前中心：${it.label}") }
            results?.query?.takeIf { lastQuery ->
                resultsAreStale || center?.let {
                    lastQuery.center != it || lastQuery.radiusKm != (parsedRadius ?: radiusKm)
                } == true
            }?.let { oldQuery ->
                Text(
                    "以下仍为上次搜索结果：${oldQuery.center.label} · ${oldQuery.radiusKm} 公里",
                    color = MaterialTheme.colorScheme.error,
                )
            }

            results?.let { searchResults ->
                Text("搜索结果", style = MaterialTheme.typography.titleLarge)
                if (!searchResults.hasCompleteCoverage && !repository.isDevelopmentData) {
                    Text(
                        "当前地区的数据覆盖不完整，结果可能有遗漏。",
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (searchResults.isEmpty) {
                    val emptyResultMessage = when {
                        repository.isDevelopmentData -> "当前演示范围内没有样例资源。"
                        !searchResults.hasCompleteCoverage ->
                            "当前范围未找到资源，但地区覆盖不完整，不能据此判断暂无公交。"
                        else -> "当前范围暂无公交资源，建议扩大半径或更换搜索中心。"
                    }
                    Text(emptyResultMessage)
                } else if (filteredStops.isEmpty() && filteredRoutes.isEmpty()) {
                    Text("当前分类暂无结果。")
                } else {
                    if (displayedStops.isNotEmpty()) {
                        if (selectedFilter == TransitFilter.ALL) {
                            Text("公交站点（${filteredStops.size}）", style = MaterialTheme.typography.titleMedium)
                        }
                        displayedStops.forEach { nearbyStop ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedStop = TransitStopSelection(nearbyStop.stop)
                                    },
                            ) {
                                Text(
                                    nearbyStop.stop.name,
                                    modifier = Modifier.padding(16.dp),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }
                    }
                    if (displayedRoutes.isNotEmpty()) {
                        if (selectedFilter == TransitFilter.ALL) {
                            Text("公交线路（${filteredRoutes.size}）", style = MaterialTheme.typography.titleMedium)
                        }
                        displayedRoutes.forEach { nearbyRoute ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedRoute = nearbyRoute },
                            ) {
                                Text(
                                    nearbyRoute.route.name,
                                    modifier = Modifier.padding(16.dp),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                        }
                    }
                    if (visibleResultLimit < filteredStops.size + filteredRoutes.size) {
                        Button(
                            onClick = { visibleResultLimit += 50 },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("加载更多 · 继续向下滚动也会自动加载")
                        }
                    }
                }
            }

            if (isSearching) {
                Text("正在搜索公交资源…", style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "地图、当前位置定位、地点候选和公交数据接入会在相应服务完成许可与隐私核验后启用。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    selectedStop?.let { selection ->
        StopDetailsDialog(
            selection = selection,
            center = results?.query?.center,
            distanceKm = results?.stops
                ?.firstOrNull { TransitSearch.stopIdentity(it.stop) == TransitSearch.stopIdentity(selection.stop) }
                ?.distanceKm,
            onDismiss = { selectedStop = null },
            onPlan = {
                selectedStop = null
                onStopSelected(selection)
            },
        )
    }

    selectedRoute?.let { nearbyRoute ->
        RouteDetailsDialog(
            nearbyRoute = nearbyRoute,
            center = results?.query?.center,
            onDismiss = { selectedRoute = null },
            onStopSelected = { selection ->
                selectedRoute = null
                onStopSelected(selection)
            },
        )
    }
}

@Composable
private fun StopDetailsDialog(
    selection: TransitStopSelection,
    center: SearchCenter?,
    distanceKm: Double?,
    onDismiss: () -> Unit,
    onPlan: () -> Unit,
) {
    val stop = selection.stop
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stop.name) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("城市：${stop.city}")
                stop.location?.let { Text("位置：${it.latitude}, ${it.longitude}") }
                distanceKm?.let { Text("距搜索中心：${"%.2f".format(it)} 公里") }
                stop.direction?.let { Text("站点方向：$it") }
                if (stop.routeNames.isNotEmpty()) {
                    Text("经过线路：${stop.routeNames.joinToString("、")}")
                }
                if (center == null) Text("搜索中心未知")
            }
        },
        confirmButton = {
            TextButton(onClick = onPlan) { Text("选择并规划") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}

@Composable
private fun RouteDetailsDialog(
    nearbyRoute: NearbyRoute,
    center: SearchCenter?,
    onDismiss: () -> Unit,
    onStopSelected: (TransitStopSelection) -> Unit,
) {
    var showFullRoute by remember(nearbyRoute.route.id) { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(nearbyRoute.route.name) },
        text = {
            Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("最近范围内站点：${"%.2f".format(nearbyRoute.distanceKm)} 公里")
                if (nearbyRoute.route.hasCompleteStopOrder) {
                    Button(onClick = { showFullRoute = !showFullRoute }) {
                        Text(if (showFullRoute) "收起全程站点" else "展开全程站点")
                    }
                } else {
                    Text("线路站序数据不完整，无法可靠展示全程站点顺序。")
                }
                nearbyRoute.route.directions.forEach { direction ->
                    val orderedStops = direction.stops.sortedWith(
                        compareBy { it.sequence ?: Int.MAX_VALUE },
                    )
                    val visibleStops = if (showFullRoute) {
                        orderedStops
                    } else {
                        orderedStops.filter { routeStop ->
                            routeStop in nearbyRoute.inRangeStops
                        }
                    }
                    Text(direction.name, style = MaterialTheme.typography.titleSmall)
                    if (visibleStops.isEmpty()) {
                        Text("该方向没有搜索范围内的站点。")
                    }
                    visibleStops.forEach { routeStop ->
                        TextButton(
                            onClick = {
                                onStopSelected(
                                    TransitStopSelection(
                                        stop = routeStop.stop,
                                        routeId = nearbyRoute.route.id,
                                        routeName = nearbyRoute.route.name,
                                        directionId = direction.directionId,
                                        directionName = direction.name,
                                    ),
                                )
                            },
                        ) {
                            Text("${routeStop.sequence?.let { "$it. " }.orEmpty()}${routeStop.stop.name}")
                        }
                    }
                }
                if (center == null) Text("搜索中心未知")
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        },
    )
}
