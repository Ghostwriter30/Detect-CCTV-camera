package com.example.data.worker

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

object PeriodicScanScheduler {

    const val UNIQUE_PERIODIC_WORK_NAME = "camguard_periodic_device_scan"
    const val UNIQUE_IMMEDIATE_WORK_NAME = "camguard_immediate_device_scan"
    const val REPEAT_INTERVAL_MINUTES = 15L
    const val STALE_GRACE_WINDOW_MS = 30_000L

    fun schedulePeriodicScan(context: Context) {
        val request = PeriodicWorkRequestBuilder<PeriodicDeviceScanWorker>(
            REPEAT_INTERVAL_MINUTES,
            TimeUnit.MINUTES
        )
            .addTag(UNIQUE_PERIODIC_WORK_NAME)
            .build()

        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
    }

    fun cancelPeriodicScan(context: Context) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(UNIQUE_PERIODIC_WORK_NAME)
    }

    fun runImmediateScan(context: Context) {
        val request = OneTimeWorkRequestBuilder<PeriodicDeviceScanWorker>()
            .addTag(UNIQUE_IMMEDIATE_WORK_NAME)
            .build()

        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(
                UNIQUE_IMMEDIATE_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                request
            )
    }

    fun observePeriodicWorkState(context: Context): Flow<WorkInfo.State?> =
        WorkManager.getInstance(context.applicationContext)
            .getWorkInfosForUniqueWorkFlow(UNIQUE_PERIODIC_WORK_NAME)
            .map { infos -> infos.firstOrNull()?.state }

    fun computeStaleCutoffMs(
        sweepStartMs: Long,
        graceWindowMs: Long = STALE_GRACE_WINDOW_MS
    ): Long = (sweepStartMs - graceWindowMs).coerceAtLeast(0L)
}
