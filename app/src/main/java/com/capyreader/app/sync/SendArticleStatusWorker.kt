package com.capyreader.app.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.jocmp.capy.Account
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class SendArticleStatusWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams), KoinComponent {
    private val account by inject<Account>()

    override suspend fun doWork(): Result {
        do {
            account.sendArticleStatus().onFailure { return Result.retry() }
        } while (account.pendingStatusCount() > 0)

        return Result.success()
    }

    companion object {
        const val WORK_NAME = "send_article_status"

        /**
         * Keeps an existing job: it sends whatever is pending when it runs, and replacing it
         * would cancel a send in progress or reset its backoff.
         */
        fun enqueue(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<SendArticleStatusWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}
