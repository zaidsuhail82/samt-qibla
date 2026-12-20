package com.zaidsuhail.samt.ui.screens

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

private class MosqueRow(val m: Mosque, val km: Double?, val fromYou: Double?)

@Composable
fun MosqueScreen(vm: SamtViewModel, onBack: () -> Unit) {
    val list by vm.mosques.collectAsState()
    val place by vm.place.collectAsState()
    val s by vm.prayer.collectAsState()
    LaunchedEffect(Unit) { vm.loadMosques() }

    var query by rememberSaveable { mutableStateOf("") }
    var nearest by rememberSaveable { mutableStateOf(true) }
    var rows by remember { mutableStateOf<List<MosqueRow>?>(null) }
    LaunchedEffect(list, place.ready, place.lat, place.lon, query, nearest) {
        val all = list ?: return@LaunchedEffect
        delay(80)
        rows = withContext(Dispatchers.Default) {
            val q = AtlasFile.normalize(query)
            val hits = if (q.isEmpty()) all else all.filter { m -> AtlasFile.normalize("${m.name} ${m.place} ${m.country}").contains(q) }
            val out = hits.map { m ->
                if (place.ready) {
                    val (b, d) = Qibla.inverse(place.lat, place.lon, m.lat, m.lon)
                    MosqueRow(m, d / 1000.0, b)
                } else {
                    MosqueRow(m, null, null)
                }
            }
            // The list arrives in order of how widely each mosque is known.
            if (nearest && place.ready) out.sortedBy { it.km } else out
        }
    }

    Column(Modifier.fillMaxSize()) {
        Header(
            ArtData.titleMosques, "المساجد", "MOSQUES · PRAYER TIMES FOR ANY OF THEM",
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
                            if (query.isEmpty()) Text("Mosque, town or country", style = Type.body.copy(color = Palette.Text3, fontSize = 16.sp))
                            inner()
                        }
                    }
                },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Chip("Nearest first", nearest && place.ready, onClick = { nearest = true })
                Chip("Best known first", !nearest || !place.ready, onClick = { nearest = false })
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
                r == null -> item { Text("Loading the mosque list…", style = Type.bodySmall, modifier = Modifier.padding(vertical = 12.dp)) }
                list?.isEmpty() == true -> item { Text("The mosque list is missing from this build.", style = Type.bodySmall, modifier = Modifier.padding(vertical = 12.dp)) }
                r.isEmpty() -> item { Text("No match. Try the English name, the town or the country.", style = Type.bodySmall, modifier = Modifier.padding(vertical = 12.dp)) }
                else -> {
                    item {
                        SmallCaps(
                            "${Angles.group(r.size.toDouble(), 0)} mosques · tap one for its prayer times",
                            Modifier.padding(top = 6.dp, bottom = 4.dp),
                        )
                    }
                    items(r, key = { it.m.key }) { row ->
                        MosqueItem(row, selected = s.mosque?.key == row.m.key) {
                            vm.updatePrayer { it.copy(mosque = row.m) }
                            onBack()
                        }
                    }
                }
            }
            item {
                Text(
                    "Mosques from Wikidata (CC0): those written about in many languages or holding 5,000 people or more. " +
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
    val qibla = remember(m.key) { Qibla.compute(m.lat, m.lon) }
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
            if (m.where.isNotBlank()) Text(m.where, style = Type.caption)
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
