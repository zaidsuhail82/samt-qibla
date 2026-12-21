package com.zaidsuhail.samt.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zaidsuhail.samt.SamtViewModel
import com.zaidsuhail.samt.core.Angles
import com.zaidsuhail.samt.core.AtlasFile
import com.zaidsuhail.samt.core.Qibla
import com.zaidsuhail.samt.data.Mosque
import com.zaidsuhail.samt.data.MosqueRepo
import com.zaidsuhail.samt.ui.art.ArtData
import com.zaidsuhail.samt.ui.components.Chip
import com.zaidsuhail.samt.ui.components.FrameIconButton
import com.zaidsuhail.samt.ui.components.Header
import com.zaidsuhail.samt.ui.components.LineIcon
import com.zaidsuhail.samt.ui.components.Notice
import com.zaidsuhail.samt.ui.components.SmallCaps
import com.zaidsuhail.samt.ui.theme.Palette
import com.zaidsuhail.samt.ui.theme.Type
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private class MosqueRow(val m: Mosque, val key: String, val km: Double?, val fromYou: Double?, val wellKnown: Boolean)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MosqueScreen(vm: SamtViewModel, onBack: () -> Unit) {
    val file by vm.mosques.collectAsState()
    val missing by vm.mosquesMissing.collectAsState()
    val atlas by vm.atlas.collectAsState()
    val place by vm.place.collectAsState()
    val s by vm.prayer.collectAsState()
    LaunchedEffect(Unit) { vm.loadMosques() }

    var query by rememberSaveable { mutableStateOf("") }
    var nearest by rememberSaveable { mutableStateOf(true) }
    var rows by remember { mutableStateOf<List<MosqueRow>?>(null) }
    var heading by remember { mutableStateOf("") }
    LaunchedEffect(file, atlas, place.ready, place.lat, place.lon, query, nearest) {
        val f = file ?: return@LaunchedEffect
        delay(120)
        val result = withContext(Dispatchers.Default) {
            val q = query.trim()
            val picked = LinkedHashMap<Int, Boolean>()
            var title: String
            if (q.isEmpty()) {
                if (nearest && place.ready) {
                    // The mosques around you; further out if there are few.
                    var near = f.nearby(place.lat, place.lon, 25.0, 200)
                    if (near.size < 8) near = f.nearby(place.lat, place.lon, 120.0, 200)
                    near.forEach { picked[it.first] = true }
                    title = "Near you"
                } else {
                    f.famous().forEach { picked[it] = true }
                    title = "Well known around the world"
                }
            } else {
                // A town's name lists its mosques; any name lists the mosques it matches.
                val town = atlas?.search(q, 3)?.firstOrNull { AtlasFile.normalize(it.name).startsWith(AtlasFile.normalize(q)) && it.population >= 2000 }
                town?.let { t -> f.nearby(t.lat, t.lon, if (t.population > 1_000_000) 15.0 else 8.0, 300).forEach { picked[it.first] = true } }
                f.search(q, 300).forEach { picked[it] = true }
                title = if (town != null) "In and around ${town.name}, and names with “$q”" else "Names with “$q”"
            }
            val out = picked.keys.map { i ->
                val m = MosqueRepo.mosque(f, i, atlas)
                val key = m.key
                if (place.ready) {
                    val (b, d) = Qibla.inverse(place.lat, place.lon, m.lat, m.lon)
                    MosqueRow(m, key, d / 1000.0, b, f.wellKnown(i))
                } else {
                    MosqueRow(m, key, null, null, f.wellKnown(i))
                }
            }.distinctBy { it.key }
            val sorted = if (nearest && place.ready) out.sortedBy { it.km } else out
            title to sorted
        }
        heading = result.first
        rows = result.second
    }

    Column(Modifier.fillMaxSize()) {
        Header(
            ArtData.titleMosques, "المساجد", "MOSQUES · NEAR YOU AND THE WORLD OVER",
            left = { FrameIconButton("back", "Back", onBack) },
        )
        Column(Modifier.padding(horizontal = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                    .semantics { contentDescription = "Search mosques" },
                decorationBox = { inner ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LineIcon("search", Palette.Gold, 20.dp)
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) Text("Mosque or town", style = Type.body.copy(color = Palette.Text3, fontSize = 16.sp))
                            inner()
                        }
                    }
                },
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Nearest first", nearest && place.ready, onClick = { nearest = true })
                Chip(if (query.isBlank()) "Best known" else "Best known first", !nearest || !place.ready, onClick = { nearest = false })
            }
            s.mosque?.let { m ->
                Notice(Palette.Gold, "Prayer times are for ${m.name}.", "Where I am", {
                    vm.updatePrayer { it.copy(mosque = null) }
                    onBack()
                })
            }
        }
        Spacer(Modifier.height(6.dp))
        val r = rows
        LazyColumn(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 18.dp),
        ) {
            when {
                missing -> item { Text("The mosque list is missing from this build.", style = Type.bodySmall, modifier = Modifier.padding(vertical = 12.dp)) }
                r == null -> item { Text("Loading the mosques…", style = Type.bodySmall, modifier = Modifier.padding(vertical = 12.dp)) }
                r.isEmpty() -> item {
                    Text(
                        if (query.isBlank()) "No mosque is mapped near here yet. Search for a town or a mosque by name."
                        else "No match. Try another spelling, the English name, or the town.",
                        style = Type.bodySmall,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                }
                else -> {
                    item {
                        SmallCaps(
                            "$heading · ${Angles.group(r.size.toDouble(), 0)} · tap one for its prayer times",
                            Modifier.padding(top = 6.dp, bottom = 4.dp),
                        )
                    }
                    items(r, key = { it.key }) { row ->
                        MosqueItem(row, selected = s.mosque?.key == row.key) {
                            vm.updatePrayer { it.copy(mosque = row.m) }
                            onBack()
                        }
                    }
                }
            }
            item {
                Text(
                    "${file?.count?.let { Angles.group(it.toDouble(), 0) + " mosques" } ?: "Mosques"} from OpenStreetMap (© OpenStreetMap contributors, ODbL) " +
                        "and Wikidata (CC0), kept inside the app so no internet is needed. Mosques of the Ahmadiyya movement are left out. " +
                        "Distances and directions are along the Earth's surface (WGS-84).",
                    style = Type.caption.copy(fontSize = 11.sp),
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
        }
    }
}

@Composable
private fun MosqueItem(row: MosqueRow, selected: Boolean, onClick: () -> Unit) {
    val m = row.m
    val qibla = remember(row.key) { Qibla.compute(m.lat, m.lon) }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .background(if (selected) Palette.Gold.copy(alpha = 0.12f) else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(m.name, style = Type.body.copy(color = if (selected) Palette.GoldPale else Palette.Text), maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (m.nameAr.isNotBlank()) Text(m.nameAr, style = Type.arabic.copy(fontSize = 14.sp, color = Palette.Text2), maxLines = 1, overflow = TextOverflow.Ellipsis)
            val where = listOfNotNull(m.where.takeIf { it.isNotBlank() }, m.capacity?.let { "holds ${Angles.group(it.toDouble(), 0)}" }, if (row.wellKnown) "well known" else null)
            if (where.isNotEmpty()) Text(where.joinToString(" · "), style = Type.caption)
            val parts = buildList {
                row.km?.let { km ->
                    val dist = if (km < 10) Angles.fmt(km, 1) else Angles.group(km, 0)
                    add("$dist km from you" + (row.fromYou?.let { ", ${Angles.compassPoint(it)}" } ?: ""))
                }
                if (qibla.distanceM > 2_000) add("Qibla there ${Angles.fmt(qibla.bearing, 1)}°") else add("at the Kaaba")
            }
            Text(parts.joinToString(" · "), style = Type.caption.copy(color = Palette.Gold.copy(alpha = 0.9f)))
        }
        if (selected) {
            Spacer(Modifier.width(8.dp))
            LineIcon("check", Palette.Gold, 22.dp, 2f)
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(Palette.Gold.copy(alpha = 0.15f)))
}
