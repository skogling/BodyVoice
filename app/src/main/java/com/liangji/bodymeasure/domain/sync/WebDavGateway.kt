package com.liangji.bodymeasure.domain.sync

enum class SyncFailure {
    INVALID_ENDPOINT,
    NOT_CONFIGURED,
    UNAUTHORIZED,
    NOT_FOUND,
    CONFLICT,
    TIMEOUT,
    NETWORK,
    SERVER,
    TOO_LARGE,
}

sealed interface UploadOutcome {
    data object Success : UploadOutcome

    data class Failure(val failure: SyncFailure, val message: String) : UploadOutcome
}

sealed interface DownloadOutcome {
    data class Success(val content: String) : DownloadOutcome

    data class Failure(val failure: SyncFailure, val message: String) : DownloadOutcome
}

interface WebDavGateway {
    suspend fun upload(settings: SyncSettings, content: String): UploadOutcome

    suspend fun download(settings: SyncSettings): DownloadOutcome
}
