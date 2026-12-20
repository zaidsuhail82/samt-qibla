package com.zaidsuhail.samt.atlas

import android.content.Context
import com.zaidsuhail.samt.core.AtlasFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** Opens the offline place file that ships inside the app. */
class AtlasRepo(private val context: Context) {
    private val _atlas = MutableStateFlow<AtlasFile?>(null)
    val atlas: StateFlow<AtlasFile?> = _atlas.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        if (_atlas.value != null) return@withContext
        _atlas.value = try {
            val afd = context.assets.openFd(PATH)
            val channel = FileInputStream(afd.fileDescriptor).channel
            AtlasFile(channel.map(FileChannel.MapMode.READ_ONLY, afd.startOffset, afd.length))
        } catch (e: Exception) {
            try {
                val bytes = context.assets.open(PATH).use { it.readBytes() }
                val buf = ByteBuffer.allocateDirect(bytes.size)
                buf.put(bytes)
                buf.flip()
                AtlasFile(buf)
            } catch (e2: Exception) {
                null
            }
        }
    }

    companion object {
        const val PATH = "atlas/places.bin"
    }
}
