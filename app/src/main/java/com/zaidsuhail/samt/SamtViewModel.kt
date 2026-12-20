package com.zaidsuhail.samt

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zaidsuhail.samt.atlas.AtlasRepo
import com.zaidsuhail.samt.core.AtlasFile
import com.zaidsuhail.samt.core.MagneticField
import com.zaidsuhail.samt.core.Place
import com.zaidsuhail.samt.core.Qibla
import com.zaidsuhail.samt.core.QiblaResult
import com.zaidsuhail.samt.core.Wmm
import com.zaidsuhail.samt.data.ChosenPlace
import com.zaidsuhail.samt.data.Fix
import com.zaidsuhail.samt.data.Prefs
import com.zaidsuhail.samt.data.Room
import com.zaidsuhail.samt.location.LocState
import com.zaidsuhail.samt.location.LocationEngine
import com.zaidsuhail.samt.sensors.HeadingEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class Source { NONE, GPS, NETWORK, SAVED, CHOSEN }

/** Everything about where you are and where the Kaaba is from there. */
data class PlaceUi(
    val ready: Boolean = false,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
    val source: Source = Source.NONE,
    val fix: Fix? = null,
    val chosen: ChosenPlace? = null,
    val nearest: Place? = null,
    val nearestKm: Double? = null,
    val qibla: QiblaResult? = null,
    val field: MagneticField? = null,
    val decimalYear: Double = 2026.0,
) {
    val displayName: String?
        get() = chosen?.name ?: nearest?.let { if ((nearestKm ?: 99.0) < 8.0) it.shortName else "Near ${it.shortName}" }
}

class SamtViewModel(app: Application) : AndroidViewModel(app) {
    val prefs = Prefs(app)
    val heading = HeadingEngine(app)
    val location = LocationEngine(app, prefs)
    private val atlasRepo = AtlasRepo(app)
    val atlas: StateFlow<AtlasFile?> = atlasRepo.atlas

    private val _chosen = MutableStateFlow(prefs.loadChosen())
    val chosen: StateFlow<ChosenPlace?> = _chosen.asStateFlow()

    private val _place = MutableStateFlow(PlaceUi())
    val place: StateFlow<PlaceUi> = _place.asStateFlow()

    private val _rooms = MutableStateFlow(prefs.rooms())
    val rooms: StateFlow<List<Room>> = _rooms.asStateFlow()

    /** The opening screen with the developer credit shows once per launch. */
    var splashDone by mutableStateOf(false)

    private var lastKey = ""

    init {
        viewModelScope.launch { atlasRepo.load() }
        viewModelScope.launch {
            combine(location.state, _chosen, atlas) { loc, chosen, at -> Triple(loc, chosen, at) }
                .collect { (loc, chosen, at) -> recompute(loc, chosen, at) }
        }
    }

    private suspend fun recompute(loc: LocState, chosen: ChosenPlace?, at: AtlasFile?) {
        val fix = loc.fix
        val (lat, lon, source) = when {
            chosen != null -> Triple(chosen.lat, chosen.lon, Source.CHOSEN)
            fix != null -> Triple(
                fix.lat,
                fix.lon,
                when {
                    fix.provider == "saved" -> Source.SAVED
                    fix.provider == "network" -> Source.NETWORK
                    else -> Source.GPS
                },
            )
            else -> {
                _place.value = PlaceUi(ready = false, fix = null)
                return
            }
        }
        val key = "%.5f,%.5f,%s,%s".format(lat, lon, source, at != null)
        if (key == lastKey) {
            _place.value = _place.value.copy(fix = fix)
            return
        }
        lastKey = key
        val ui = withContext(Dispatchers.Default) {
            val now = System.currentTimeMillis()
            val year = Wmm.decimalYear(now)
            val heightKm = (fix?.altitudeM ?: 0.0).coerceIn(-1.0, 9.0) / 1000.0
            val field = Wmm.field(lat, lon, if (source == Source.CHOSEN) 0.0 else heightKm, year)
            val q = Qibla.compute(lat, lon)
            val near = at?.nearest(lat, lon)
            PlaceUi(
                ready = true, lat = lat, lon = lon, source = source, fix = fix, chosen = chosen,
                nearest = near?.first, nearestKm = near?.second, qibla = q, field = field, decimalYear = year,
            )
        }
        heading.declination = ui.field?.declination ?: 0.0
        _place.value = ui
    }

    fun onStart() {
        heading.start()
        location.start()
    }

    fun onStop() {
        heading.stop()
        location.stop()
    }

    fun permissionChanged() {
        location.stop()
        location.start()
    }

    fun choosePlace(p: Place) {
        val c = ChosenPlace(p.shortName, p.lat, p.lon)
        prefs.saveChosen(c)
        _chosen.value = c
    }

    fun backToGps() {
        prefs.saveChosen(null)
        _chosen.value = null
    }

    fun saveRoom(room: Room) {
        val list = listOf(room) + _rooms.value.filter { it.id != room.id }
        prefs.saveRooms(list)
        _rooms.value = list
    }

    fun deleteRoom(id: Long) {
        val list = _rooms.value.filter { it.id != id }
        prefs.saveRooms(list)
        _rooms.value = list
    }
}
