package com.fourat.masar.app

import android.app.Application
import androidx.hilt.work.HiltWorkerFactory
import androidx.work.Configuration
import com.fourat.masar.app.wear.WearPublisher
import com.fourat.masar.app.widget.WidgetUpdater
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject

@HiltAndroidApp
class MasarApp : Application(), Configuration.Provider {
    @Inject lateinit var workerFactory: HiltWorkerFactory

    @Inject lateinit var wearPublisher: WearPublisher

    @Inject lateinit var widgetUpdater: WidgetUpdater

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(workerFactory).build()

    override fun onCreate() {
        super.onCreate()
        // Both observe the live session for the whole process lifetime; they are cheap
        // (throttled, distinct) and stop doing work when nothing is recording.
        wearPublisher.start()
        widgetUpdater.start()
    }
}
