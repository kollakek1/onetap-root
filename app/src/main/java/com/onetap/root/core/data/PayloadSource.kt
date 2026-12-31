package com.onetap.root.core.data

import android.content.res.AssetManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/**
 * Source of the exploit payload files (see [com.onetap.root.core.engine.PayloadContract]).
 * Logical names are flat file names such as `wacom99491`, `target.conf`, `ko_src.ko`.
 */
interface PayloadSource {
    /** Names currently available in the payload. */
    suspend fun names(): Set<String>

    /** Bytes for [name], or null when the file is absent / unreadable / invalid name. */
    suspend fun read(name: String): ByteArray?
}

/** Reads payload files from APK assets (default folder `assets/payload/`). */
class AssetPayloadSource(
    private val assets: AssetManager,
    private val assetDir: String = DEFAULT_ASSET_DIR,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PayloadSource {

    override suspend fun names(): Set<String> = withContext(ioDispatcher) {
        try {
            assets.list(assetDir)?.toSet().orEmpty()
        } catch (e: IOException) {
            emptySet()
        }
    }

    override suspend fun read(name: String): ByteArray? {
        if (!isValidName(name)) return null
        return withContext(ioDispatcher) {
            try {
                assets.open("$assetDir/$name").use { it.readBytes() }
            } catch (e: IOException) {
                null
            }
        }
    }

    companion object {
        const val DEFAULT_ASSET_DIR = "payload"

        /** Flat file names only: no path separators, no traversal. */
        fun isValidName(name: String): Boolean =
            name.isNotBlank() && name != "." && name != ".." && !name.contains('/') && !name.contains('\\')
    }
}

/** Reads payload files from a host directory (debug / adb push / tests on JVM). */
class DirectoryPayloadSource(
    private val dir: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PayloadSource {

    override suspend fun names(): Set<String> = withContext(ioDispatcher) {
        dir.listFiles()?.filter { it.isFile }?.map { it.name }?.toSet().orEmpty()
    }

    override suspend fun read(name: String): ByteArray? {
        if (!AssetPayloadSource.isValidName(name)) return null
        return withContext(ioDispatcher) {
            val file = File(dir, name)
            if (!file.isFile) null else try {
                file.readBytes()
            } catch (e: IOException) {
                null
            }
        }
    }
}

/** In-memory payload for unit tests and previews. */
class MapPayloadSource(files: Map<String, ByteArray>) : PayloadSource {
    private val files: Map<String, ByteArray> = files.mapValues { it.value.copyOf() }

    override suspend fun names(): Set<String> = files.keys

    override suspend fun read(name: String): ByteArray? = files[name]?.copyOf()
}
