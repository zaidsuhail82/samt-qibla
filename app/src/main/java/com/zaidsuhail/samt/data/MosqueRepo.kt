package com.zaidsuhail.samt.data

import android.content.Context
import com.zaidsuhail.samt.core.AtlasFile
import com.zaidsuhail.samt.core.MosqueFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/**
 * Every named mosque in OpenStreetMap and the well-known ones from Wikidata, from mosques.bin inside the app.
 * Mapped straight from the APK, so only the parts in use are read.
 */
class MosqueRepo(private val context: Context) {
    private val _file = MutableStateFlow<MosqueFile?>(null)
    val file: StateFlow<MosqueFile?> = _file.asStateFlow()
    private val _missing = MutableStateFlow(false)
    val missing: StateFlow<Boolean> = _missing.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        if (_file.value != null) return@withContext
        val f = try {
            val afd = context.assets.openFd(PATH)
            MosqueFile(FileInputStream(afd.fileDescriptor).channel.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.length))
        } catch (e: Exception) {
            try {
                val bytes = context.assets.open(PATH).use { it.readBytes() }
                MosqueFile(ByteBuffer.allocateDirect(bytes.size).put(bytes).also { it.flip() })
            } catch (e2: Exception) {
                null
            }
        }
        _file.value = f
        _missing.value = f == null
    }

    companion object {
        const val PATH = "atlas/mosques.bin"

        /** A mosque from the file as the prayer settings keep it, with its town and time zone from the atlas. */
        fun mosque(file: MosqueFile, i: Int, atlas: AtlasFile?): Mosque {
            val (name, ar, en) = file.names(i)
            val town = file.town(i).takeIf { it >= 0 && atlas != null && it < atlas.count }?.let { atlas!!.place(it) }
            return Mosque(
                name = if (en.isNotBlank() && !name.any { it.code < 0x0250 && it.isLetter() }) en else name,
                nameAr = ar.ifBlank { if (name.any { it in '\u0600'..'\u06FF' }) name else "" },
                lat = file.lat(i),
                lon = file.lon(i),
                country = town?.country.orEmpty(),
                place = town?.let { listOfNotNull(it.name, it.region?.takeIf { r -> r != it.name && r != it.country }).joinToString(", ") }.orEmpty(),
                tz = town?.timeZone.orEmpty(),
                capacity = file.capacity(i),
            )
        }
    }
}
