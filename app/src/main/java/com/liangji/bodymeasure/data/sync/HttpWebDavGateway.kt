package com.liangji.bodymeasure.data.sync

import com.liangji.bodymeasure.domain.backup.BackupCodec
import com.liangji.bodymeasure.domain.sync.DownloadOutcome
import com.liangji.bodymeasure.domain.sync.SyncFailure
import com.liangji.bodymeasure.domain.sync.SyncSettings
import com.liangji.bodymeasure.domain.sync.UploadOutcome
import com.liangji.bodymeasure.domain.sync.WebDavGateway
import com.liangji.bodymeasure.domain.sync.WebDavTarget
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.Base64
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Singleton
class HttpWebDavGateway @Inject constructor() : WebDavGateway {
    override suspend fun upload(settings: SyncSettings, content: String): UploadOutcome =
        withContext(Dispatchers.IO) {
            val body = content.toByteArray(Charsets.UTF_8)
            when (val result = exchange(settings, "PUT", body)) {
                is GatewayResult.Success -> UploadOutcome.Success
                is GatewayResult.Failure -> UploadOutcome.Failure(result.failure, result.message)
            }
        }

    override suspend fun download(settings: SyncSettings): DownloadOutcome = withContext(Dispatchers.IO) {
        when (val result = exchange(settings, "GET", null)) {
            is GatewayResult.Success -> DownloadOutcome.Success(result.content)
            is GatewayResult.Failure -> DownloadOutcome.Failure(result.failure, result.message)
        }
    }

    private fun exchange(settings: SyncSettings, method: String, body: ByteArray?): GatewayResult {
        if (settings.username.isBlank() || settings.password.isBlank()) {
            return GatewayResult.Failure(SyncFailure.NOT_CONFIGURED, Messages.notConfigured)
        }
        val url = WebDavTarget.resolve(settings.endpoint, settings.fileName)
            ?: return GatewayResult.Failure(SyncFailure.INVALID_ENDPOINT, Messages.endpoint)
        if (body != null && body.size > BackupCodec.MAX_FILE_BYTES) {
            return GatewayResult.Failure(SyncFailure.TOO_LARGE, Messages.tooLarge)
        }

        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                doInput = true
                doOutput = body != null
                setRequestProperty("Authorization", basicAuth(settings))
                setRequestProperty("Overwrite", "T")
                if (body != null) {
                    setRequestProperty("Content-Type", "application/json; charset=utf-8")
                }
            }
            if (body != null) {
                connection.outputStream.use { it.write(body) }
            }
            val code = connection.responseCode
            when {
                code !in SUCCESS_RANGE -> GatewayResult.Failure(failureOf(code), messageOf(code))
                body != null -> GatewayResult.Success("")
                else -> GatewayResult.Success(connection.readCappedText())
            }
        } catch (_: OversizeException) {
            GatewayResult.Failure(SyncFailure.TOO_LARGE, Messages.tooLarge)
        } catch (_: SocketTimeoutException) {
            GatewayResult.Failure(SyncFailure.TIMEOUT, Messages.timeout)
        } catch (_: IOException) {
            GatewayResult.Failure(SyncFailure.NETWORK, Messages.network)
        } finally {
            connection?.disconnect()
        }
    }

    private fun HttpURLConnection.readCappedText(): String = inputStream.use { input ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (output.size() + read > BackupCodec.MAX_FILE_BYTES) throw OversizeException()
            output.write(buffer, 0, read)
        }
        output.toString(Charsets.UTF_8.name())
    }

    private fun basicAuth(settings: SyncSettings): String {
        val credentials = "${settings.username}:${settings.password}".toByteArray(Charsets.UTF_8)
        return "Basic ${Base64.getEncoder().encodeToString(credentials)}"
    }

    private fun failureOf(code: Int): SyncFailure = when (code) {
        401, 403 -> SyncFailure.UNAUTHORIZED
        404 -> SyncFailure.NOT_FOUND
        408 -> SyncFailure.TIMEOUT
        409, 412, 507 -> SyncFailure.CONFLICT
        405, 501 -> SyncFailure.INVALID_ENDPOINT
        else -> SyncFailure.SERVER
    }

    private fun messageOf(code: Int): String = when (code) {
        401, 403 -> Messages.unauthorized
        404 -> Messages.notFound
        409, 412, 507 -> Messages.conflict
        405, 501 -> Messages.methodNotAllowed
        else -> Messages.server(code)
    }

    private class OversizeException : Exception()

    private sealed interface GatewayResult {
        data class Success(val content: String) : GatewayResult

        data class Failure(val failure: SyncFailure, val message: String) : GatewayResult
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 30_000
        val SUCCESS_RANGE = 200..299
    }

    private object Messages {
        const val notConfigured = "还没有填好网盘账号和密码。"
        const val endpoint = "网盘地址看起来不对，请填写 http:// 或 https:// 开头的完整地址。"
        const val unauthorized = "网盘拒绝了这次连接，请检查账号和密码。有些网盘需要先生成专用密码。"
        const val notFound = "云端还没有备份文件，可以先手动上传一次。"
        const val conflict = "云端路径没有准备好，请先在网盘里建好这个文件夹。"
        const val methodNotAllowed = "这个地址不支持直接读写文件，请换成网盘的 WebDAV 地址。"
        const val timeout = "连接网盘超时，稍后再试。"
        const val network = "连不上网盘，请检查网络后再试。"
        const val tooLarge = "备份内容超过了 8 MB，暂时无法上传。"

        fun server(code: Int): String = "网盘返回了错误（$code），稍后再试。"
    }
}
