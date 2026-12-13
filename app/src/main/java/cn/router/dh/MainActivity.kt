package cn.router.dh

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import cn.router.dh.roadbook.RoutePlanningRepository
import cn.router.dh.roadbook.UnavailableRoutePlanningRepository
import cn.router.dh.transit.PlaceDiscoveryRepository
import cn.router.dh.transit.TransitDataRepository
import cn.router.dh.transit.UnavailableTransitRepository
import cn.router.dh.transit.UnavailablePlaceDiscoveryRepository

class MainActivity : ComponentActivity() {
    private val transitRepository: TransitDataRepository by lazy {
        if (BuildConfig.DEBUG) {
            Class.forName("cn.router.dh.transit.SampleTransitRepository")
                .getDeclaredConstructor()
                .newInstance() as TransitDataRepository
        } else {
            UnavailableTransitRepository()
        }
    }
    private val routePlanningRepository: RoutePlanningRepository by lazy {
        if (BuildConfig.DEBUG) {
            Class.forName("cn.router.dh.roadbook.SampleRoutePlanningRepository")
                .getDeclaredConstructor()
                .newInstance() as RoutePlanningRepository
        } else {
            UnavailableRoutePlanningRepository()
        }
    }
    private val placeDiscoveryRepository: PlaceDiscoveryRepository by lazy {
        UnavailablePlaceDiscoveryRepository()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
                Surface {
                    RoadbookApp(
                        context = applicationContext,
                        transitRepository = transitRepository,
                        routePlanningRepository = routePlanningRepository,
                        placeDiscoveryRepository = placeDiscoveryRepository,
                    )
                }
            }
        }
    }
}
