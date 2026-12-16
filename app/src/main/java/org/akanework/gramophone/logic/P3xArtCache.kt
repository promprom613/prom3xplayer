package org.akanework.gramophone.logic

import android.content.Context
import java.io.File

/**
 * Persistent cache for the cover picture embedded inside a song file.
 * Reading it again means opening and parsing the audio file every time, which is slow on old
 * phones. The file name contains the song id and the file's modified time, so a retagged song
 * automatically gets a fresh entry.
 */
object P3xArtCache {
    private const val DIR = "p3x_art"
    private const val MAX_BYTES = 96L * 1024 * 1024
    private const val TRIM_TO = 64L * 1024 * 1024

    fun fileFor(context: Context, id: Long, songFile: File?): File? {
        if (songFile == null) return null
        return File(File(context.cacheDir, DIR), "${id}_${songFile.lastModified()}.img")
    }

    fun put(file: File, bytes: ByteArray) {
        try {
            val dir = file.parentFile ?: return
            dir.mkdirs()
            val tmp = File(dir, file.name + ".tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(file)) tmp.delete()
        } catch (e: Exception) {
            // cache is best effort
        }
    }

    /** Keeps the cache below its size limit by deleting the oldest entries first. */
    fun trim(context: Context) {
        try {
            val files = File(context.cacheDir, DIR).listFiles() ?: return
            var total = files.sumOf { it.length() }
            if (total <= MAX_BYTES) return
            // covers that were handed to songs without art must survive, or those songs change
            val keep = context.applicationContext.getSharedPreferences("p3x_random_cover_map", 0)
                .all.values.mapNotNull { it as? String }.toSet()
            for (f in files.sortedBy { it.lastModified() }) {
                if (total <= TRIM_TO) break
                if (f.name in keep) continue
                total -= f.length()
                f.delete()
            }
        } catch (e: Exception) {
            // ignore
        }
    }

    /**
     * A cover borrowed from another song, for songs without one. The same song always gets the
     * same borrowed cover once picked. Null when the option is off or nothing is cached yet.
     */
    @Volatile
    private var poolFiles: List<File> = emptyList()
    @Volatile
    private var poolDistinct: List<File> = emptyList()
    private val memo = java.util.concurrent.ConcurrentHashMap<Long, File>()
    @Volatile
    private var poolStamp = -1L
    @Volatile
    private var poolCheckedAt = 0L

    /** The list of borrowable covers, re-read only when the cache folder actually changed. */
    private fun pool(dir: File): List<File> {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - poolCheckedAt > 5_000L || poolStamp < 0) {
            poolCheckedAt = now
            val stamp = dir.lastModified()
            if (stamp != poolStamp || poolFiles.isEmpty()) {
                poolStamp = stamp
                poolFiles = dir.listFiles { f -> f.name.endsWith(".img") && f.length() > 0 }
                    ?.sortedBy { it.name } ?: emptyList()
                poolDistinct = distinct(poolFiles)
            }
        }
        return poolFiles
    }

    /** Covers that look the same (same byte size) count once, or one album would fill the pool. */
    private fun distinct(all: List<File>): List<File> {
        val seen = HashSet<Long>()
        val out = ArrayList<File>()
        for (f in all) if (seen.add(f.length())) out.add(f)
        return out
    }

    /**
     * The same song gets the same borrowed cover every time. The pick is spread over distinct
     * covers with a mixed hash, and is only saved once the pool is big enough, so the first few
     * cached covers do not get handed to every song for good.
     */
    fun randomFor(context: Context, id: Long): File? {
        try {
            val ctx = context.applicationContext
            if (!androidx.preference.PreferenceManager.getDefaultSharedPreferences(ctx)
                    .getBoolean("p3x_random_cover", true)) return null
            memo[id]?.let { return it }
            val dir = File(ctx.cacheDir, DIR)
            val map = ctx.getSharedPreferences("p3x_random_cover_map", 0)
            val saved = map.getString("d$id", null)?.let { File(dir, it) }
            if (saved != null && saved.length() > 0) return saved.also { memo[id] = it }
            val prefix = id.toString() + "_"
            pool(dir)
            val all = poolDistinct.filter { !it.name.startsWith(prefix) }
            if (all.isEmpty()) return null
            var h = id * -7046029254386353131L
            h = h xor (h ushr 32)
            val pick = all[Math.floorMod(h, all.size.toLong()).toInt()]
            if (all.size >= 8) {
                map.edit().putString("d$id", pick.name).apply()
                memo[id] = pick
            }
            return pick
        } catch (e: Exception) {
            return null
        }
    }
}
