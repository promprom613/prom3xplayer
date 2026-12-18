package org.akanework.gramophone.logic

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Backup and restore of all settings, likes, history and playlists (not music, not caches). */
object P3xBackup {
    private val dirs = listOf("shared_prefs", "files")

    fun write(c: Context, uri: Uri): Boolean = try {
        val root = File(c.applicationInfo.dataDir)
        c.contentResolver.openOutputStream(uri)!!.use { out ->
            ZipOutputStream(out.buffered()).use { z ->
                for (d in dirs) File(root, d).walkTopDown().filter { it.isFile && it.length() < 20_000_000 }
                    .forEach { f ->
                        z.putNextEntry(ZipEntry(f.relativeTo(root).path))
                        f.inputStream().use { it.copyTo(z) }
                        z.closeEntry()
                    }
            }
        }
        true
    } catch (e: Exception) {
        false
    }

    fun read(c: Context, uri: Uri): Boolean = try {
        val root = File(c.applicationInfo.dataDir).canonicalFile
        var n = 0
        c.contentResolver.openInputStream(uri)!!.use { inp ->
            ZipInputStream(inp.buffered()).use { z ->
                while (true) {
                    val e = z.nextEntry ?: break
                    val dest = File(root, e.name).canonicalFile
                    val ok = !e.isDirectory && dirs.any { dest.path.startsWith(File(root, it).path + File.separator) }
                    if (!ok) continue
                    dest.parentFile?.mkdirs()
                    dest.outputStream().use { z.copyTo(it) }
                    n++
                }
            }
        }
        n > 0
    } catch (e: Exception) {
        false
    }
}
