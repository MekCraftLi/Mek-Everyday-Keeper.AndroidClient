package com.mekcraft.everydaykeeper.ui.apps.journal

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import com.mekcraft.everydaykeeper.core.model.JournalEntryPayload
import com.mekcraft.everydaykeeper.core.model.JournalUpsertRequest
import com.mekcraft.everydaykeeper.core.ulid.Ulid
import com.mekcraft.everydaykeeper.data.local.SettingsStore
import com.mekcraft.everydaykeeper.data.remote.NetworkClientProvider
import com.mekcraft.everydaykeeper.data.remote.RouteManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class JournalDraft(
    val title: String = "",
    val tagsText: String = "",
    val bodyMd: String = "",
) {
    val isNotEmpty: Boolean
        get() = title.isNotBlank() || bodyMd.isNotBlank() || tagsText.isNotBlank()
}

data class UploadedJournalImage(
    val assetId: String,
    val markdownSnippet: String,
)

class JournalRepository(context: Context) {
    private val appContext = context.applicationContext
    private val settingsStore = SettingsStore(appContext)
    private val api = NetworkClientProvider.apiClient
    private val draftPrefs = appContext.getSharedPreferences("keeper_journal_draft", Context.MODE_PRIVATE)

    suspend fun resolveBaseUrlAndToken(): Pair<String, String> = withContext(Dispatchers.IO) {
        val settings = settingsStore.load()
        val activeUrl = runCatching {
            RouteManager.resolveBaseUrl(appContext, settings)
        }.getOrNull().takeUnless { it.isNullOrBlank() } ?: settings.baseUrl
        activeUrl.trimEnd('/') to settings.authToken.trim()
    }

    suspend fun loadEntries(
        daysBack: Int = 365,
        limit: Int = 150,
        query: String = "",
    ): Result<Pair<String, List<JournalEntryPayload>>> = withContext(Dispatchers.IO) {
        val (baseUrl, token) = resolveBaseUrlAndToken()
        if (baseUrl.isBlank() || token.isBlank()) {
            return@withContext Result.failure(IllegalStateException("请先在「设置」中配置服务端地址与 Token"))
        }
        val nowMs = System.currentTimeMillis()
        val fromMs = (nowMs - daysBack.toLong() * 86_400_000L).coerceAtLeast(0L)
        api.listJournal(baseUrl, token, fromMs, nowMs + 60_000L, limit, query)
            .map { entries -> baseUrl to entries }
    }

    suspend fun createEntry(
        title: String,
        bodyMd: String,
        tags: List<String>,
        occurredAtMs: Long,
    ): Result<JournalEntryPayload> = withContext(Dispatchers.IO) {
        val (baseUrl, token) = resolveBaseUrlAndToken()
        if (baseUrl.isBlank() || token.isBlank()) {
            return@withContext Result.failure(IllegalStateException("服务端未配置"))
        }
        api.createJournal(
            baseUrl = baseUrl,
            token = token,
            payload = JournalUpsertRequest(
                id = Ulid.generate(occurredAtMs),
                title = title.trim(),
                bodyMd = bodyMd,
                occurredAt = occurredAtMs,
                tags = tags,
            ),
        )
    }

    suspend fun updateEntry(
        entryId: String,
        title: String,
        bodyMd: String,
        tags: List<String>,
        occurredAtMs: Long,
    ): Result<JournalEntryPayload> = withContext(Dispatchers.IO) {
        val (baseUrl, token) = resolveBaseUrlAndToken()
        if (baseUrl.isBlank() || token.isBlank()) {
            return@withContext Result.failure(IllegalStateException("服务端未配置"))
        }
        api.updateJournal(
            baseUrl = baseUrl,
            token = token,
            entryId = entryId,
            payload = JournalUpsertRequest(
                title = title.trim(),
                bodyMd = bodyMd,
                occurredAt = occurredAtMs,
                tags = tags,
            ),
        )
    }

    suspend fun deleteEntry(entryId: String): Result<Boolean> = withContext(Dispatchers.IO) {
        val (baseUrl, token) = resolveBaseUrlAndToken()
        if (baseUrl.isBlank() || token.isBlank()) {
            return@withContext Result.failure(IllegalStateException("服务端未配置"))
        }
        api.deleteJournal(baseUrl, token, entryId)
    }

    suspend fun uploadImageUri(uri: Uri): Result<UploadedJournalImage> = withContext(Dispatchers.IO) {
        runCatching {
            val (baseUrl, token) = resolveBaseUrlAndToken()
            val settings = settingsStore.load()
            if (baseUrl.isBlank() || token.isBlank()) {
                error("服务端未配置，无法上传图片")
            }

            val bytes = appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                ?: error("无法读取所选图片")
            if (bytes.isEmpty()) error("图片内容为空")

            val mimeType = appContext.contentResolver.getType(uri) ?: "image/jpeg"
            val sha256 = sha256Hex(bytes)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            val width = bounds.outWidth.takeIf { it > 0 }
            val height = bounds.outHeight.takeIf { it > 0 }

            val nowMs = System.currentTimeMillis()
            val assetId = Ulid.generate(nowMs)
            val exists = api.headAssetExists(baseUrl, token, sha256).getOrDefault(false)

            val putRes = api.putAssetStream(
                baseUrl = baseUrl,
                token = token,
                assetId = assetId,
                deviceId = settings.deviceId.ifBlank { "android-journal" },
                kind = "journal_image",
                mimeType = mimeType,
                sha256 = sha256,
                capturedAtMs = nowMs,
                instantDedup = exists,
                openStream = { ByteArrayInputStream(bytes) },
                sizeBytes = bytes.size.toLong(),
                width = width,
                height = height,
                metadataJson = """{"source":"android_journal"}""",
            )
            if (putRes.isFailure) {
                throw putRes.exceptionOrNull() ?: IllegalStateException("上传失败")
            }

            val displayName = resolveName(uri)
                ?.substringBeforeLast('.')
                ?.trim()
                ?.takeIf { it.isNotEmpty() && !it.startsWith("image") }
                ?: "插图 ${SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(nowMs))}"

            UploadedJournalImage(
                assetId = assetId,
                markdownSnippet = "![$displayName](keeper://asset/$assetId)",
            )
        }
    }

    fun loadDraft(): JournalDraft {
        return JournalDraft(
            title = draftPrefs.getString("title", "").orEmpty(),
            tagsText = draftPrefs.getString("tags", "").orEmpty(),
            bodyMd = draftPrefs.getString("body", "").orEmpty(),
        )
    }

    fun saveDraft(draft: JournalDraft) {
        draftPrefs.edit()
            .putString("title", draft.title)
            .putString("tags", draft.tagsText)
            .putString("body", draft.bodyMd)
            .apply()
    }

    fun clearDraft() {
        draftPrefs.edit().clear().apply()
    }

    private fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) sb.append("%02x".format(b))
        return sb.toString()
    }

    private fun resolveName(uri: Uri): String? {
        return runCatching {
            appContext.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }
}
