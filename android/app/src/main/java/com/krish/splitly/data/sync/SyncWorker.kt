package com.krish.splitly.data.sync

import android.content.Context
import androidx.work.*
import com.krish.splitly.SplitlyApp
import com.krish.splitly.data.*
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class SyncEngine(private val repo: Repository) {

    /** Push the outbox in order, then pull each group's change log. */
    suspend fun syncAll(): ListenableWorker.Result {
        try {
            for (op in repo.pendingOutbox()) {
                val req = Request.Builder().url(BASE + op.path)
                    .method(op.method, op.body?.toRequestBody(JSON_MT)).build()
                repo.http.newCall(req).execute().use { r ->
                    when {
                        r.isSuccessful -> repo.removeOutbox(op.id)
                        r.code in 400..499 -> repo.removeOutbox(op.id) // 409 conflict or invalid: drop, pull will reconcile
                        else -> return ListenableWorker.Result.retry()  // 5xx: try again later
                    }
                }
            }
            for (g in repo.groupIds()) pull(g)
            return ListenableWorker.Result.success()
        } catch (e: IOException) {
            return ListenableWorker.Result.retry()
        }
    }

    private suspend fun pull(groupId: String) {
        while (true) {
            val since = repo.lastSeq(groupId)
            val req = Request.Builder().url("$BASE/groups/$groupId/changes?since=$since").build()
            val changes = repo.http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return
                json.decodeFromString<List<ChangeDto>>(r.body!!.string())
            }
            changes.forEach { repo.applyChange(groupId, it) }
            if (changes.size < 200) return   // caught up
        }
    }
}

class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result =
        (applicationContext as SplitlyApp).sync.syncAll()

    companion object {
        fun enqueue(ctx: Context) {
            val req = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(ctx)
                .enqueueUniqueWork("sync", ExistingWorkPolicy.APPEND_OR_REPLACE, req)
        }
    }
}