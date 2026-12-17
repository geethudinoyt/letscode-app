package com.letscode.buddy

import android.app.Application
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.letscode.buddy.calls.CallNotifier
import com.letscode.buddy.calls.CloudSyncWorker
import com.letscode.buddy.calls.RoomWatchdog
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import java.util.concurrent.TimeUnit

class LetsCodeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ServiceLocator.init(this)
        runCatching { PDFBoxResourceLoader.init(applicationContext) }
        CallNotifier.ensureChannels(this)
        ServiceLocator.modelManager.refresh()
        scheduleBackgroundCloudSync()
        // Arm the keep-alive watchdog right away so a previously enabled alert link can revive.
        RoomWatchdog.ensureScheduled(this)
    }

    private fun scheduleBackgroundCloudSync() {
        runCatching {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<CloudSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                "buddy-cloud-sync",
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
