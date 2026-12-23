package com.fourat.masar.core.data.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.fourat.masar.core.data.repo.WorkoutRepository
import com.fourat.masar.core.tracking.Gpx
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Writes a workout as GPX into the cache and returns a share intent through the app's FileProvider. */
@Singleton
class GpxExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val workouts: WorkoutRepository,
) {
    suspend fun export(workoutId: Long): Uri? = write(workoutId)?.let { FileProvider.getUriForFile(context, "${context.packageName}.files", it) }

    internal suspend fun write(workoutId: Long): File? = withContext(Dispatchers.IO) {
        val w = workouts.get(workoutId) ?: return@withContext null
        val points = workouts.points(workoutId).ifEmpty { return@withContext null }
        val dir = File(context.cacheDir, "gpx").apply { mkdirs() }
        // Routes are private: a shared copy is not kept around longer than the app receiving it needs.
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > KEEP_MS }?.forEach { it.delete() }
        val date = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm", Locale.ROOT).format(Instant.ofEpochMilli(w.startTimeMs).atZone(ZoneId.systemDefault()))
        val safe = w.title.replace(Regex("[^\\p{L}\\p{M}\\p{N} _-]"), "").trim().replace(' ', '_').ifEmpty { "workout" }
        File(dir, "${date}_$safe.gpx").apply {
            // Written piece by piece: a long ride as one string takes tens of megabytes.
            bufferedWriter().use { Gpx.writeTo(it, w.title, w.sport, w.startTimeMs, points) }
        }
    }

    fun shareIntent(uri: Uri, title: String): Intent = Intent.createChooser(
        Intent(Intent.ACTION_SEND).apply {
            type = "application/gpx+xml"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        },
        title,
    )

    private companion object { const val KEEP_MS = 24 * 3_600_000L }
}
