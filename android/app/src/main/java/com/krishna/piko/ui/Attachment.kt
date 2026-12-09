package com.krishna.piko.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns

data class Attachment(
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
)

object AttachmentValidator {
    const val MAX_BYTES = 20L * 1024L * 1024L

    private val allowedExact = setOf(
        "application/pdf",
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "text/plain",
        "text/markdown",
        "text/csv",
    )

    private val allowedPrefixes = listOf("image/")

    fun mimeAllowed(mime: String?): Boolean {
        val value = mime?.lowercase()?.trim().orEmpty()
        if (value.isBlank()) return false
        if (value in allowedExact) return true
        return allowedPrefixes.any { value.startsWith(it) }
    }

    fun read(context: Context, uri: Uri): Result<Attachment> {
        return try {
            val resolver = context.contentResolver
            val mime = resolver.getType(uri)
            if (!mimeAllowed(mime)) {
                return Result.failure(IllegalArgumentException("type"))
            }
            var name = "attachment"
            var size = -1L
            resolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex >= 0) name = cursor.getString(nameIndex) ?: name
                    if (sizeIndex >= 0) size = cursor.getLong(sizeIndex)
                }
            }
            if (size < 0L) {
                resolver.openInputStream(uri)?.use { input ->
                    size = input.readBytes().size.toLong()
                } ?: return Result.failure(IllegalArgumentException("read"))
            }
            if (size > MAX_BYTES) {
                return Result.failure(IllegalArgumentException("size"))
            }
            Result.success(
                Attachment(
                    uri = uri,
                    displayName = name,
                    mimeType = mime.orEmpty(),
                    sizeBytes = size,
                ),
            )
        } catch (_: SecurityException) {
            Result.failure(IllegalArgumentException("permission"))
        } catch (_: Exception) {
            Result.failure(IllegalArgumentException("read"))
        }
    }

    /** On-device llama path is text-only today. */
    fun multimodalSupported(): Boolean = false
}
