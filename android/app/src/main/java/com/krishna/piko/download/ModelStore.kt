package com.krishna.piko.download

import com.krishna.piko.catalog.ModelSpec
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class ModelStore(private val root: File) {
    fun isReady(spec: ModelSpec): Boolean {
        val marker = marker(spec)
        if (!marker.isFile || marker.readText() != expectedMarker(spec)) return false
        return if (spec.archive) extractDir(spec).isDirectory else modelFile(spec).isFile
    }

    fun modelFile(spec: ModelSpec): File = File(root, spec.fileName)

    fun extractDir(spec: ModelSpec): File = File(root, spec.id)

    fun partialFile(spec: ModelSpec): File = File(root, spec.fileName + ".partial")

    fun hasPartial(spec: ModelSpec): Boolean {
        val partial = partialFile(spec)
        return partial.isFile && partial.length() > 0L && partial.length() < spec.fileBytes
    }

    fun partialBytes(spec: ModelSpec): Long {
        val partial = partialFile(spec)
        return if (partial.isFile) partial.length().coerceAtMost(spec.fileBytes) else 0L
    }

    fun partialPercent(spec: ModelSpec): Int {
        if (spec.fileBytes <= 0L) return 0
        return ((partialBytes(spec) * 100) / spec.fileBytes).toInt().coerceIn(0, 99)
    }

    fun hasSpaceFor(spec: ModelSpec, cushionBytes: Long = 80L * 1024L * 1024L): Boolean {
        root.mkdirs()
        val free = root.usableSpace
        val already = partialBytes(spec)
        val remaining = (spec.fileBytes - already).coerceAtLeast(0L)
        return free >= remaining + cushionBytes
    }

    fun clearCorrupt(spec: ModelSpec) {
        modelFile(spec).delete()
        partialFile(spec).delete()
        marker(spec).delete()
        val dir = extractDir(spec)
        if (dir.exists()) dir.deleteRecursively()
    }

    suspend fun download(spec: ModelSpec, onProgress: (Long, Long) -> Unit): File {
        root.mkdirs()
        if (isReady(spec)) {
            onProgress(spec.fileBytes, spec.fileBytes)
            return if (spec.archive) extractDir(spec) else modelFile(spec)
        }
        if (!hasSpaceFor(spec)) {
            error("Not enough free storage for ${spec.displayName}")
        }
        val partial = partialFile(spec)
        var checksumTries = 0
        var last: Exception? = null
        repeat(4) { attempt ->
            try {
                downloadOnce(spec, partial, onProgress, allowRestart = true)
                if (partial.length() < spec.fileBytes) {
                    error("Download closed early at ${partial.length()} of ${spec.fileBytes}")
                }
                verify(spec, partial)
                return finishDownload(spec, partial)
            } catch (error: Exception) {
                last = error
                val checksum = error.message?.contains("Checksum") == true
                if (checksum) {
                    checksumTries += 1
                    if (checksumTries >= 2) throw error
                } else if (attempt == 3) {
                    throw error
                }
            }
        }
        throw last ?: IllegalStateException("Download failed")
    }

    private fun finishDownload(spec: ModelSpec, partial: File): File {
        val dest = modelFile(spec)
        if (dest.exists()) dest.delete()
        if (!partial.renameTo(dest)) {
            partial.copyTo(dest, overwrite = true)
            partial.delete()
        }
        if (spec.archive) {
            val dir = extractDir(spec)
            if (dir.exists()) dir.deleteRecursively()
            extractTarBz2(dest, dir)
        }
        marker(spec).writeText(expectedMarker(spec))
        return if (spec.archive) extractDir(spec) else dest
    }

    private fun downloadOnce(
        spec: ModelSpec,
        partial: File,
        onProgress: (Long, Long) -> Unit,
        allowRestart: Boolean,
    ) {
        var offset = if (partial.isFile) partial.length() else 0L
        if (offset > spec.fileBytes || (offset > 0L && spec.fileName.endsWith(".gguf") && !startsWithGguf(partial))) {
            partial.delete()
            offset = 0L
        }
        if (offset == spec.fileBytes) return
        val connection = openFollowing(spec.url, offset)
        try {
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                val reason = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                error("Download failed ($code) ${reason.take(180)}")
            }
            val range = parseContentRange(connection.getHeaderField("Content-Range"))
            when (chooseWrite(code, offset, range, spec.fileBytes)) {
                WriteMode.RESTART -> {
                    if (!allowRestart) error("The server did not resume at byte $offset")
                    connection.disconnect()
                    val fresh = File(partial.absolutePath + ".redo")
                    if (fresh.exists()) fresh.delete()
                    downloadOnce(spec, fresh, onProgress, allowRestart = false)
                    if (fresh.length() != spec.fileBytes) {
                        val got = fresh.length()
                        fresh.delete()
                        error("Download closed early at $got of ${spec.fileBytes}")
                    }
                    if (partial.exists() && !partial.delete()) fresh.copyTo(partial, overwrite = true)
                    if (!fresh.renameTo(partial)) {
                        fresh.copyTo(partial, overwrite = true)
                        fresh.delete()
                    }
                }
                WriteMode.FROM_START -> {
                    if (offset > 0L) {
                        val side = File(partial.absolutePath + ".redo")
                        if (side.exists()) side.delete()
                        writeBody(connection, side, 0L, spec.fileBytes, onProgress)
                        if (side.length() != spec.fileBytes) {
                            val got = side.length()
                            side.delete()
                            error("Download closed early at $got of ${spec.fileBytes}")
                        }
                        if (partial.exists()) partial.delete()
                        if (!side.renameTo(partial)) {
                            side.copyTo(partial, overwrite = true)
                            side.delete()
                        }
                    } else {
                        writeBody(connection, partial, 0L, spec.fileBytes, onProgress)
                    }
                }
                WriteMode.APPEND -> writeBody(connection, partial, offset, spec.fileBytes, onProgress)
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun writeBody(
        connection: HttpURLConnection,
        dest: File,
        already: Long,
        fileBytes: Long,
        onProgress: (Long, Long) -> Unit,
    ) {
        val append = already > 0L
        connection.inputStream.use { input ->
            FileOutputStream(dest, append).use { output ->
                copyWithProgress(input, output, already, fileBytes, onProgress)
                output.fd.sync()
            }
        }
    }

    private fun copyWithProgress(
        input: InputStream,
        output: FileOutputStream,
        already: Long,
        fileBytes: Long,
        onProgress: (Long, Long) -> Unit,
    ) {
        val buffer = ByteArray(256 * 1024)
        var written = already
        while (written < fileBytes) {
            val n = input.read(buffer)
            if (n < 0) break
            val room = (fileBytes - written).toInt()
            val take = minOf(n, room)
            output.write(buffer, 0, take)
            written += take
            onProgress(written, fileBytes)
            if (take < n) break
        }
    }

    private fun openFollowing(url: String, offset: Long): HttpURLConnection {
        var current = url
        repeat(5) {
            val connection = (URL(current).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 30_000
                readTimeout = 180_000
                setRequestProperty("User-Agent", "piko")
                setRequestProperty("Accept-Encoding", "identity")
                if (offset > 0L) setRequestProperty("Range", "bytes=$offset-")
            }
            connection.connect()
            val code = connection.responseCode
            if (code !in 300..399) return connection
            val next = connection.getHeaderField("Location")
            connection.disconnect()
            if (next.isNullOrBlank()) error("Download redirect had no location")
            current = URL(URL(current), next).toString()
        }
        error("Download redirected too many times")
    }

    private fun startsWithGguf(file: File): Boolean {
        if (file.length() < 4L) return false
        file.inputStream().use { input ->
            val magic = ByteArray(4)
            return input.read(magic) == 4 &&
                magic[0] == 'G'.code.toByte() &&
                magic[1] == 'G'.code.toByte() &&
                magic[2] == 'U'.code.toByte() &&
                magic[3] == 'F'.code.toByte()
        }
    }

    private fun verify(spec: ModelSpec, file: File) {
        val size = file.length()
        if (size != spec.fileBytes) {
            if (size > spec.fileBytes) file.delete()
            error("Download size $size does not match ${spec.fileBytes}")
        }
        if (spec.sha256.isNotBlank()) {
            val hash = sha256(file)
            if (!hash.equals(spec.sha256, ignoreCase = true)) {
                file.delete()
                error("Checksum does not match for ${spec.displayName}")
            }
        }
    }

    private fun marker(spec: ModelSpec) = File(root, spec.id + ".ready")

    private fun expectedMarker(spec: ModelSpec): String {
        return if (spec.sha256.isNotBlank()) spec.sha256 else "size:${spec.fileBytes}"
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(1024 * 1024)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun extractTarBz2(archive: File, dest: File) {
        dest.mkdirs()
        BZip2CompressorInputStream(archive.inputStream().buffered()).use { compressed ->
            TarArchiveInputStream(compressed).use { tar ->
                var entry = tar.nextEntry
                while (entry != null) {
                    val out = resolveSafe(dest, entry.name)
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { tar.copyTo(it) }
                    }
                    entry = tar.nextEntry
                }
            }
        }
    }

    private fun resolveSafe(root: File, name: String): File {
        val dest = File(root, name).canonicalFile
        val base = root.canonicalFile
        val prefix = base.path + File.separator
        if (dest != base && !dest.path.startsWith(prefix)) {
            error("Archive entry escapes the model directory")
        }
        return dest
    }
}
