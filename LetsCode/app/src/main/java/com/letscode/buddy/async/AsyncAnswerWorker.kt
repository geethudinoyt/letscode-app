package com.letscode.buddy.async

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.letscode.buddy.ServiceLocator
import com.letscode.buddy.core.RuntimePrefs
import kotlinx.coroutines.CancellationException
import java.util.concurrent.TimeUnit

/**
 * Background worker for async Q&A: answers queued questions as soon as a connection (and/or an
 * installed on-device model) is available, then notifies. Unique work is chained with
 * APPEND_OR_REPLACE so a new question never cancels one already being answered.
 */
class AsyncAnswerWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext
        ServiceLocator.init(app)
        runCatching { RuntimePrefs.sync(app, ServiceLocator.settings.get()) }
        val summary = try {
            AsyncAnswerRunner.processPending(
                context = app,
                db = ServiceLocator.database,
                ask = { doc, question -> ServiceLocator.buddy.ask(doc, question, emptyList()) {} },
                askGeneral = { question -> ServiceLocator.buddy.answerGeneral(question, emptyList()) {} },
            )
        } catch (c: CancellationException) {
            throw c
        } catch (_: Throwable) {
            return Result.retry()
        }
        return if (summary.shouldRetry) Result.retry() else Result.success()
    }

    companion object {
        const val WORK_NAME = "buddy-async-answers"

        fun enqueue(context: Context) {
            runCatching {
                val app = context.applicationContext
                runCatching { ServiceLocator.init(app) }
                // An installed on-device model can answer basic questions with no network at all.
                val localReady = runCatching { ServiceLocator.llm.ready }.getOrDefault(false)
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(if (localReady) NetworkType.NOT_REQUIRED else NetworkType.CONNECTED)
                    .build()
                val request = OneTimeWorkRequestBuilder<AsyncAnswerWorker>()
                    .setConstraints(constraints)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build()
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
            }
        }
    }
}
