package com.zaidsuhail.samt.ui.screens

import com.zaidsuhail.samt.ui.theme.WithTextScale
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.zaidsuhail.samt.SamtViewModel
import com.zaidsuhail.samt.core.Angles
import com.zaidsuhail.samt.core.Place
import com.zaidsuhail.samt.core.Qibla
import com.zaidsuhail.samt.core.Wmm
import com.zaidsuhail.samt.ui.art.ArtData
import com.zaidsuhail.samt.ui.components.FrameIconButton
import com.zaidsuhail.samt.ui.components.GoldButton
import com.zaidsuhail.samt.ui.components.Header
import com.zaidsuhail.samt.ui.components.Jadwal
import com.zaidsuhail.samt.ui.components.LineButton
import com.zaidsuhail.samt.ui.components.LineIcon
import com.zaidsuhail.samt.ui.components.Notice
import com.zaidsuhail.samt.ui.components.SmallCaps
import com.zaidsuhail.samt.ui.theme.Fonts
import com.zaidsuhail.samt.ui.theme.Palette
import com.zaidsuhail.samt.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun AtlasScreen(vm: SamtViewModel, onUsed: () -> Unit, onBack: () -> Unit) {
    val atlas by vm.atlas.collectAsState()
    val place by vm.place.collectAsState()
    val chosen by vm.chosen.collectAsState()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Place>>(emptyList()) }
    var nearby by remember { mutableStateOf<List<Pair<Place, Double>>>(emptyList()) }
    var open by remember { mutableStateOf<Place?>(null) }

    LaunchedEffect(query, atlas) {
        val a = atlas ?: return@LaunchedEffect
        delay(120)
        results = if (query.isBlank()) emptyList() else withContext(Dispatchers.Default) { a.search(query, 40) }
    }
    LaunchedEffect(place.lat, place.lon, atlas, place.ready) {
        val a = atlas ?: return@LaunchedEffect
        if (!place.ready) return@LaunchedEffect
        nearby = withContext(Dispatchers.Default) { a.nearby(place.lat, place.lon, 40.0, 15, minPopulation = 1000) }
    }

    Column(Modifier.fillMaxSize()) {
        Header(ArtData.titleAtlas, "الأطلس", "ATLAS · NO INTERNET NEEDED", left = { FrameIconButton("back", "Back", onBack) })
        Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SmallCaps(if (atlas != null) "Search ${Angles.group(atlas!!.count.toDouble(), 0)} towns and cities" else "Loading places…")
            BasicTextField(
                value = query,
                onValueChange = { query = it.take(60) },
                singleLine = true,
                textStyle = Type.body.copy(fontSize = 16.sp),
                cursorBrush = SolidColor(Palette.Gold),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .background(Palette.Panel)
                    .border(1.dp, Palette.Gold.copy(alpha = 0.6f))
                    .padding(horizontal = 12.dp, vertical = 13.dp)
                    .semantics { contentDescription = "Search places" },
                decorationBox = { inner ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LineIcon("search", Palette.Gold, 20.dp)
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) Text("Town, city or district", style = Type.body.copy(color = Palette.Text3, fontSize = 16.sp))
                            inner()
                        }
                    }
                },
            )
            chosen?.let {
                Notice(Palette.Gold, "Using a chosen place: ${it.name}.", "Use GPS", { vm.backToGps() })
            }
        }
        Spacer(Modifier.height(10.dp))
        LazyColumn(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            if (query.isBlank()) {
                if (place.ready && place.nearest != null) {
                    item {
                        Jadwal(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            SmallCaps("You are near")
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(place.nearest!!.name, style = Type.value.copy(fontSize = 22.sp))
                                    Text(listOfNotNull(place.nearest!!.region, place.nearest!!.country).joinToString(", "), style = Type.bodySmall)
                                    val km = place.nearestKm ?: 0.0
                                    if (km >= 0.3) {
                                        val (b, _) = Qibla.inverse(place.nearest!!.lat, place.nearest!!.lon, place.lat, place.lon)
                                        Text("${Angles.fmt(km, 1)} km ${Angles.compassPoint(b)} of its centre", style = Type.caption)
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("${Angles.fmt(place.qibla?.bearing ?: 0.0, 2)}°", style = Type.value.copy(color = Palette.Gold, fontSize = 22.sp))
                                    Text("Qibla", style = Type.caption)
                                }
                            }
                        }
                    }
                }
                if (nearby.isNotEmpty()) {
                    item { SmallCaps("Nearby · Qibla from true north", Modifier.padding(top = 12.dp, bottom = 6.dp)) }
                    items(nearby, key = { it.first.index }) { (p, km) -> PlaceRow(p, "${Angles.fmt(km, 1)} km away") { open = p } }
                }
            } else {
                if (results.isEmpty()) item { Text("No match yet. Try the English spelling.", style = Type.bodySmall, modifier = Modifier.padding(vertical = 12.dp)) }
                items(results, key = { it.index }) { p -> PlaceRow(p, listOfNotNull(p.region, p.country).joinToString(", ")) { open = p } }
            }
            item {
                Text(
                    "Place names from GeoNames (geonames.org), CC BY 4.0.",
                    style = Type.caption.copy(fontSize = 11.sp),
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
        }
    }

    open?.let { p ->
        PlaceDialog(p, onDismiss = { open = null }, onUse = {
            vm.choosePlace(p)
            open = null
            onUsed()
        })
    }
}

@Composable
private fun PlaceRow(p: Place, sub: String, onClick: () -> Unit) {
    val q = remember(p.index) { Qibla.compute(p.lat, p.lon) }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(p.name, style = Type.body)
            Text(sub, style = Type.caption)
        }
        Text("${Angles.fmt(q.bearing, 2)}°", style = Type.value.copy(fontFamily = Fonts.Display, fontWeight = FontWeight.SemiBold, color = Palette.Gold))
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Gold.copy(alpha = 0.15f)))
}

@Composable
private fun PlaceDialog(p: Place, onDismiss: () -> Unit, onUse: () -> Unit) {
    val q = remember(p.index) { Qibla.compute(p.lat, p.lon) }
    val decl = remember(p.index) { Wmm.field(p.lat, p.lon, 0.0, Wmm.decimalYear(System.currentTimeMillis())).declination }
    Dialog(onDismissRequest = onDismiss) { WithTextScale {
        Jadwal(Modifier.fillMaxWidth().background(Palette.Ink)) {
            Text(p.name, style = Type.value.copy(fontSize = 24.sp))
            Text(listOfNotNull(p.region, p.country).joinToString(", "), style = Type.bodySmall)
            Spacer(Modifier.height(10.dp))
            InfoLine("Qibla", "${Angles.fmt(q.bearing, 2)}° from true north")
            InfoLine("Same, from east/west", Angles.fromEastWest(q.bearing))
            InfoLine("On a magnetic compass", "${Angles.fmt(Angles.norm360(q.bearing - decl), 2)}°")
            InfoLine("Distance to the Kaaba", "${Angles.group(q.distanceM / 1000.0, 0)} km")
            InfoLine("Coordinates", "${Angles.latDec(p.lat, 4)}, ${Angles.lonDec(p.lon, 4)}")
            if (p.population > 0) InfoLine("Population", Angles.group(p.population.toDouble(), 0))
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LineButton("Close", onDismiss, Modifier.weight(1f))
                GoldButton("Use this place", onUse, Modifier.weight(1.4f), icon = "pin")
            }
        }
    } }
}

@Composable
private fun InfoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = Type.caption, modifier = Modifier.weight(1f))
        Text(value, style = Type.bodySmall.copy(color = Palette.Text))
    }
}
