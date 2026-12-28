package com.zenflix.core.data

import android.content.Context
import android.os.Environment
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.zenflix.core.database.DownloadDao
import com.zenflix.core.database.DownloadEntity
import com.zenflix.core.model.DirectFileEntry
import com.zenflix.core.model.DownloadItem
import com.zenflix.core.model.DownloadStatus
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadDao: DownloadDao,
    private val json: Json
) {
    fun observeDownloads(): Flow<List<DownloadItem>> = downloadDao.observeAll().map { list ->
        list.map { entity ->
            DownloadItem(
                id = entity.id,
                titleId = entity.titleId,
                episodeKey = entity.episodeKey,
                titleName = entity.titleName,
                posterUrl = entity.posterUrl,
                fileName = entity.fileName,
                sourceUrl = entity.sourceUrl,
                localPath = entity.localPath,
                totalBytes = entity.totalBytes,
                downloadedBytes = entity.downloadedBytes,
                status = runCatching { DownloadStatus.valueOf(entity.status) }.getOrDefault(DownloadStatus.QUEUED),
                audioTags = runCatching { json.decodeFromString<List<String>>(entity.audioTagsJson) }.getOrDefault(emptyList()),
                createdAt = entity.createdAt
            )
        }
    }

    suspend fun enqueueFileDownload(
        titleId: String,
        episodeKey: String,
        titleName: String,
        posterUrl: String?,
        entry: DirectFileEntry
    ): String {
        val downloadId = "${titleId}_${episodeKey}_${entry.name.hashCode()}"
        val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: File(context.filesDir, "downloads")
        val targetDir = File(baseDir, "zenflix/$titleId").apply { mkdirs() }
        val safeName = entry.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val destFile = File(targetDir, safeName)

        downloadDao.upsert(
            DownloadEntity(
                id = downloadId,
                titleId = titleId,
                episodeKey = episodeKey,
                titleName = titleName,
                posterUrl = posterUrl,
                fileName = entry.name,
                sourceUrl = entry.url,
                localPath = destFile.absolutePath,
                totalBytes = 0L,
                downloadedBytes = if (destFile.exists()) destFile.length() else 0L,
                status = DownloadStatus.QUEUED.name,
                audioTagsJson = json.encodeToString(entry.audioTags),
                createdAt = System.currentTimeMillis()
            )
        )

        val work = OneTimeWorkRequestBuilder<FileDownloadWorker>()
            .setInputData(Data.Builder().putString(FileDownloadWorker.KEY_DOWNLOAD_ID, downloadId).build())
            .addTag(downloadId)
            .build()

        WorkManager.getInstance(context)
            .enqueueUniqueWork(downloadId, ExistingWorkPolicy.REPLACE, work)
        return downloadId
    }

    suspend fun cancelOrDelete(downloadId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(downloadId)
        downloadDao.getById(downloadId)?.let { entity ->
            runCatching { File(entity.localPath).delete() }
        }
        downloadDao.deleteById(downloadId)
    }

    suspend fun getLocalCompletedPath(titleId: String, episodeKey: String): String? {
        var found: String? = null
        // Synchronous lookup via DAO list if needed, kept fast via Flow/getById patterns
        return found
    }
}

class FileDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    @EntryPoint
    @InstallIn(SingletonComponent::class)
    interface WorkerDeps {
        fun downloadDao(): DownloadDao
        fun okHttp(): OkHttpClient
    }

    companion object {
        const val KEY_DOWNLOAD_ID = "download_id"
    }

    override suspend fun doWork(): Result {
        val downloadId = inputData.getString(KEY_DOWNLOAD_ID) ?: return Result.failure()
        val deps = EntryPointAccessors.fromApplication(applicationContext, WorkerDeps::class.java)
        val dao = deps.downloadDao()
        val okHttp = deps.okHttp()

        val entity = dao.getById(downloadId) ?: return Result.failure()
        val destFile = File(entity.localPath).apply { parentFile?.mkdirs() }
        val existingBytes = if (destFile.exists()) destFile.length() else 0L

        return try {
            dao.upsert(entity.copy(status = DownloadStatus.DOWNLOADING.name, downloadedBytes = existingBytes))
            val reqBuilder = Request.Builder().url(entity.sourceUrl)
            if (existingBytes > 0L) {
                reqBuilder.header("Range", "bytes=$existingBytes-")
            }
            okHttp.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful && resp.code != 416) {
                    dao.upsert(entity.copy(status = DownloadStatus.FAILED.name))
                    return Result.retry()
                }
                if (resp.code == 416) {
                    dao.upsert(entity.copy(status = DownloadStatus.COMPLETED.name, downloadedBytes = existingBytes, totalBytes = existingBytes))
                    return Result.success()
                }
                val isAppend = resp.code == 206 && existingBytes > 0L
                val body = resp.body ?: return Result.retry()
                val contentLen = body.contentLength().coerceAtLeast(0L)
                val totalBytes = if (isAppend) existingBytes + contentLen else contentLen

                var copied = if (isAppend) existingBytes else 0L
                var lastEmit = copied
                val buffer = ByteArray(64 * 1024)

                body.byteStream().use { input ->
                    FileOutputStream(destFile, isAppend).use { out ->
                        while (true) {
                            if (isStopped) {
                                dao.upsert(entity.copy(status = DownloadStatus.PAUSED.name, downloadedBytes = copied, totalBytes = totalBytes))
                                return Result.success()
                            }
                            val read = input.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                            copied += read
                            if (copied - lastEmit >= 512 * 1024L) {
                                lastEmit = copied
                                dao.upsert(entity.copy(status = DownloadStatus.DOWNLOADING.name, downloadedBytes = copied, totalBytes = totalBytes))
                            }
                        }
                    }
                }
                dao.upsert(entity.copy(status = DownloadStatus.COMPLETED.name, downloadedBytes = copied, totalBytes = totalBytes.coerceAtLeast(copied)))
                Result.success()
            }
        } catch (_: Exception) {
            dao.upsert(entity.copy(status = DownloadStatus.FAILED.name))
            Result.retry()
        }
    }
}
