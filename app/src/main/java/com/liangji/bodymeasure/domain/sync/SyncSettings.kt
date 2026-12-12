package com.liangji.bodymeasure.domain.sync

import java.time.Instant

data class SyncSettings(
    val enabled: Boolean = false,
    val endpoint: String = "",
    val username: String = "",
    val password: String = "",
    val fileName: String = DEFAULT_FILE_NAME,
    val lastSyncAt: Instant? = null,
) {
    val isReady: Boolean
        get() = endpoint.isNotBlank() &&
            username.isNotBlank() &&
            password.isNotBlank() &&
            WebDavTarget.resolve(endpoint, fileName) != null

    companion object {
        const val DEFAULT_FILE_NAME = "身语备份.json"
    }
}

enum class SyncDirection {
    PULL,
    PUSH,
}
