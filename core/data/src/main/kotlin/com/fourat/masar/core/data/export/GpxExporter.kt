package com.fourat.masar.core.data.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.fourat.masar.core.data.repo.WorkoutRepository
import com.fourat.masar.core.tracking.Gpx
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

/** Writes a workout as GPX into the cache and returns a share intent through the app's FileProvider. */
@Singleton
class GpxExporter @Inject constructor(
    @ApplicationContext private val context: Context,
    private val workouts: WorkoutRepository,
) {
    suspend fun export(workoutId: Long): Uri? = withContext(Dispatchers.IO) {
        val w = workouts.get(workoutId) ?: return@withContext null
        val points = workouts.points(workoutId)
        val dir = File(context.cacheDir, "gpx").apply { mkdirs() }
        val date = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm").format(Instant.ofEpochMilli(w.startTimeMs).atZone(ZoneId.systemDefault()))
        val safe = w.title.replace(Regex("[^A-Za-z0-9\\u0600-\\u06FF _-]"), "").trim().replace(' ', '_').ifEmpty { "workout" }
        val file = File(dir, "${date}_$safe.gpx")
        file.writeText(Gpx.write(w.title, w.sport, w.startTimeMs, points))
        FileProvider.getUriForFile(context, "${context.packageName}.files", file)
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
}
