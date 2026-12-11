package com.rs.db.local

import com.rs.Settings
import com.google.gson.JsonParser
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.AtomicMoveNotSupportedException

object LocalFileStore {
    @JvmStatic
    fun root(): File = File(Settings.getConfig().savePath).canonicalFile.also {
        Files.createDirectories(it.toPath())
    }

    @JvmStatic
    fun file(relativePath: String): File {
        val root = root().toPath()
        val target = root.resolve(relativePath).normalize()
        if (!target.startsWith(root) || target == root) throw IOException("Save path escapes its root")
        var part = root
        for (component in root.relativize(target)) {
            part = part.resolve(component)
            if (Files.isSymbolicLink(part)) throw IOException("Symbolic links are not permitted inside saves: $relativePath")
        }
        Files.createDirectories(target.parent)
        return target.toFile()
    }

    /** Validate existing records before startup hooks can replace invalid state with defaults. */
    @JvmStatic
    fun validateJsonRecords() {
        Files.walk(root().toPath()).use { paths ->
            paths.forEach { path ->
                if (Files.isSymbolicLink(path)) throw IOException("Symbolic link inside saves: $path")
                if (path.fileName.toString().endsWith(".json", true)) {
                    if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw IOException("Invalid save record: $path")
                    validateJson(path)
                }
            }
        }
    }

    private fun validateJson(path: Path) {
        try {
            Files.newBufferedReader(path, StandardCharsets.UTF_8).use { input ->
                JsonReader(input).use { reader ->
                    reader.strictness = Strictness.STRICT
                    val value = JsonParser.parseReader(reader)
                    if ((!value.isJsonObject && !value.isJsonArray) || reader.peek() != com.google.gson.stream.JsonToken.END_DOCUMENT)
                        throw IOException("Save record must contain one JSON object or array: $path")
                }
            }
        } catch (error: Exception) {
            throw IOException("Unreadable or malformed save record; original preserved: $path", error)
        }
    }

    @JvmStatic
    fun read(relativePath: String): String? {
        val path = file(relativePath).toPath()
        if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) return null
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw IOException("Save record is not a regular file: $relativePath")
        return Files.readString(path, StandardCharsets.UTF_8)
    }

    @JvmStatic
    @Synchronized
    fun writeAtomic(relativePath: String, contents: String) {
        val target = file(relativePath).toPath()
        if (Files.exists(target, LinkOption.NOFOLLOW_LINKS) && relativePath.endsWith(".json", true)) validateJson(target)
        val temporary = Files.createTempFile(target.parent, ".save-", ".tmp")
        try {
            Files.newBufferedWriter(temporary, StandardCharsets.UTF_8).use { it.write(contents) }
            if (relativePath.endsWith(".json", true)) validateJson(temporary)
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temporary)
        }
    }
}
