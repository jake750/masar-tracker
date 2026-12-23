package com.fourat.masar.core.data.health

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.BackoffPolicy
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fourat.masar.core.data.repo.SettingsRepository
import com.fourat.masar.core.data.repo.WorkoutRepository
import com.fourat.masar.core.model.Workout
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

/** Runs [write] for each workout; one that is refused does not hold up the rest. False when any failed. */
internal suspend fun syncEach(workouts: List<Workout>, write: suspend (Workout) -> Unit): Boolean {
    var allDone = true
    for (w in workouts) {
        try {
            write(w)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            allDone = false
        }
    }
    return allDone
}

/**
 * Pushes every workout that is not yet in Health Connect. Runs after each save and retries with
 * backoff, so a workout finished while Health Connect was updating still arrives later.
 */
@HiltWorker
class HealthConnectSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val health: HealthConnectManager,
    private val workouts: WorkoutRepository,
    private val settings: SettingsRepository,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        if (!settings.current().healthConnect) return Result.success()
        if (health.availability() != HealthConnectAvailability.AVAILABLE) return Result.success()
        if (!health.hasWriteAccess()) return Result.success()
        val allDone = syncEach(workouts.notInHealthConnect()) { w ->
            val id = health.writeWorkout(w, workouts.points(w.id))
            if (id != null) workouts.setHealthConnectId(w.id, id)
        }
        return when {
            allDone -> Result.success()
            runAttemptCount < 5 -> Result.retry()
            else -> Result.failure()
        }
    }

    companion object {
        fun enqueue(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "health-connect-sync",
                ExistingWorkPolicy.REPLACE,
                OneTimeWorkRequestBuilder<HealthConnectSyncWorker>()
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build(),
            )
        }
    }
}
