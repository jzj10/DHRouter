package cn.router.dh.transit

import android.content.Context
import androidx.core.content.edit

/** Persists the last search center, radius and selected result category. */
class F001StateStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun readCenter(): SearchCenter? {
        val label = preferences.getString(KEY_CENTER_LABEL, null) ?: return null
        val latitude = preferences.getString(KEY_CENTER_LATITUDE, null)?.toDoubleOrNull() ?: return null
        val longitude = preferences.getString(KEY_CENTER_LONGITUDE, null)?.toDoubleOrNull() ?: return null
        return runCatching { SearchCenter(label, GeoPoint(latitude, longitude)) }.getOrNull()
    }

    fun saveCenter(center: SearchCenter?) {
        preferences.edit {
            if (center == null) {
                remove(KEY_CENTER_LABEL)
                remove(KEY_CENTER_LATITUDE)
                remove(KEY_CENTER_LONGITUDE)
            } else {
                putString(KEY_CENTER_LABEL, center.label)
                putString(KEY_CENTER_LATITUDE, center.location.latitude.toString())
                putString(KEY_CENTER_LONGITUDE, center.location.longitude.toString())
            }
        }
    }

    fun readRadiusKm(): Int = preferences.getInt(
        KEY_RADIUS_KM,
        TransitSearchQuery.DEFAULT_RADIUS_KM,
    ).coerceIn(TransitSearchQuery.MIN_RADIUS_KM, TransitSearchQuery.MAX_RADIUS_KM)

    fun saveRadiusKm(radiusKm: Int) {
        preferences.edit {
            putInt(
                KEY_RADIUS_KM,
                radiusKm.coerceIn(TransitSearchQuery.MIN_RADIUS_KM, TransitSearchQuery.MAX_RADIUS_KM),
            )
        }
    }

    fun readFilter(): TransitFilter = preferences.getString(KEY_FILTER, null)
        ?.let { saved -> TransitFilter.entries.firstOrNull { it.name == saved } }
        ?: TransitFilter.ALL

    fun saveFilter(filter: TransitFilter) {
        preferences.edit { putString(KEY_FILTER, filter.name) }
    }

    private companion object {
        const val PREFERENCES_NAME = "f001_search_state"
        const val KEY_CENTER_LABEL = "center_label"
        const val KEY_CENTER_LATITUDE = "center_latitude"
        const val KEY_CENTER_LONGITUDE = "center_longitude"
        const val KEY_RADIUS_KM = "radius_km"
        const val KEY_FILTER = "filter"
    }
}
