package com.apols.utils

import com.apols.config.AppConfig
import java.io.File
import java.util.UUID

data class UploadedFile(
    val url: String,
    val thumbnailUrl: String? = null,
    val fileName: String,
    val fileSize: Long
)

class FileUploader {

    fun uploadFile(fileBytes: ByteArray, fileName: String): UploadedFile {
        // Create uploads directory if it doesn't exist
        val uploadDir = File(AppConfig.uploadDir)
        if (!uploadDir.exists()) {
            uploadDir.mkdirs()
        }

        // Generate unique filename
        val uniqueFileName = "${UUID.randomUUID()}_$fileName"
        val file = File(uploadDir, uniqueFileName)

        // Save file
        file.writeBytes(fileBytes)

        // In production, you might want to:
        // 1. Generate thumbnail for images
        // 2. Upload to cloud storage (AWS S3, etc.)
        // 3. Compress images
        // 4. Validate file type and size

        return UploadedFile(
            url = "/uploads/$uniqueFileName",
            fileName = uniqueFileName,
            fileSize = fileBytes.size.toLong()
        )
    }

    fun deleteFile(fileName: String): Boolean {
        val file = File("${AppConfig.uploadDir}/$fileName")
        return file.delete()
    }
}
