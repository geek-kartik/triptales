package com.triptales.server.services

import com.triptales.server.api.MediaUploadRequest
import com.triptales.server.api.MediaUploadResponse
import com.triptales.server.config.ServerConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import java.io.File
import java.util.Base64
import java.util.UUID

interface MediaStorageService {
    suspend fun store(request: MediaUploadRequest): MediaUploadResponse
}

class LocalDiskMediaStorageService(private val uploadDir: File) : MediaStorageService {
    init {
        uploadDir.mkdirs()
    }

    override suspend fun store(request: MediaUploadRequest): MediaUploadResponse {
        val ext = request.fileName.substringAfterLast('.', "jpg")
            .lowercase()
            .filter { it.isLetterOrDigit() }
            .ifBlank { "jpg" }
        val safeName = "${UUID.randomUUID()}.$ext"
        val bytes = Base64.getDecoder().decode(request.base64Data)
        File(uploadDir, safeName).writeBytes(bytes)
        return MediaUploadResponse(
            url = "/uploads/$safeName",
            storageMode = "local"
        )
    }
}

/**
 * S3-compatible / MinIO upload adapter that falls back to local disk when MinIO is unavailable.
 */
class S3OrLocalMediaStorageService(
    private val config: ServerConfig,
    private val localFallback: LocalDiskMediaStorageService
) : MediaStorageService {
    private val client = HttpClient(CIO) {
        engine { requestTimeout = 5_000 }
    }

    override suspend fun store(request: MediaUploadRequest): MediaUploadResponse {
        if (!config.storageMode.equals("s3", ignoreCase = true)) {
            return localFallback.store(request)
        }
        val ext = request.fileName.substringAfterLast('.', "jpg")
            .lowercase()
            .filter { it.isLetterOrDigit() }
            .ifBlank { "jpg" }
        val key = "${UUID.randomUUID()}.$ext"
        val bytes = Base64.getDecoder().decode(request.base64Data)
        val url = "${config.s3Endpoint.trimEnd('/')}/${config.s3Bucket}/$key"

        return runCatching {
            val res = client.put(url) {
                contentType(ContentType.parse(request.contentType))
                setBody(bytes)
            }
            if (res.status.isSuccess()) {
                MediaUploadResponse(url = url, storageMode = "s3-minio")
            } else {
                localFallback.store(request)
            }
        }.getOrElse {
            localFallback.store(request)
        }
    }
}
