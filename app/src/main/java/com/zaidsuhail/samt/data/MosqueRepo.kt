package com.zaidsuhail.samt.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/** The world's best-known mosques, from the list that ships inside the app (built from Wikidata). */
class MosqueRepo(private val context: Context) {
    private val _list = MutableStateFlow<List<Mosque>?>(null)
    val list: StateFlow<List<Mosque>?> = _list.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        if (_list.value != null) return@withContext
        _list.value = try {
            context.assets.open(PATH).bufferedReader(Charsets.UTF_8).use { r -> parse(r.readLines()) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    companion object {
        const val PATH = "atlas/mosques.tsv"

        fun parse(lines: List<String>): List<Mosque> {
            if (lines.isEmpty()) return emptyList()
            val col = lines.first().split('\t').withIndex().associate { it.value to it.index }
            fun List<String>.at(name: String) = col[name]?.let { getOrNull(it) }?.trim().orEmpty()
            return lines.drop(1).mapNotNull { line ->
                val r = line.split('\t')
                val lat = r.at("lat").toDoubleOrNull() ?: return@mapNotNull null
                val lon = r.at("lon").toDoubleOrNull() ?: return@mapNotNull null
                val name = r.at("name").ifBlank { return@mapNotNull null }
                Mosque(
                    name = name,
                    nameAr = r.at("name_ar"),
                    lat = lat,
                    lon = lon,
                    country = r.at("country"),
                    place = r.at("place"),
                    tz = r.at("tz"),
                    capacity = r.at("capacity").toDoubleOrNull()?.toInt()?.takeIf { it > 0 },
                )
            }.distinctBy { it.key }
        }
    }
}
