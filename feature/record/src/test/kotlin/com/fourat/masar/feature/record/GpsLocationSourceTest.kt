package com.fourat.masar.feature.record

import android.app.Application
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.getSystemService
import androidx.test.core.app.ApplicationProvider
import com.fourat.masar.core.model.LocationSample
import com.fourat.masar.core.tracking.SamplingRequest
import com.fourat.masar.feature.record.location.GpsLocationSource
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Robolectric has no Play services, like a phone where they are missing or broken. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GpsLocationSourceTest {
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val manager = app.getSystemService<LocationManager>()!!
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val got = CopyOnWriteArrayList<LocationSample>()

    @Before fun setUp() {
        shadowOf(app).grantPermissions(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.ACCESS_COARSE_LOCATION)
        shadowOf(manager).setProviderEnabled(LocationManager.GPS_PROVIDER, true)
    }

    @After fun tearDown() = scope.cancel()

    private fun pump(seconds: Long) {
        repeat(seconds.toInt()) {
            shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
            Thread.sleep(5) // the samples are built on a background thread
        }
    }

    private fun gpsFix(lat: Double) = shadowOf(manager).simulateLocation(
        Location(LocationManager.GPS_PROVIDER).apply {
            latitude = lat
            longitude = 35.2034
            accuracy = 6f
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
        },
    )

    @Test
    fun withoutTheFusedProvider_thePhonesOwnGpsDelivers() {
        val source = GpsLocationSource(app)
        source.startClock()
        scope.launch { source.updates(SamplingRequest(1_000, 500, 0f, true)).collect { got += it } }
        pump(2)
        gpsFix(31.9038)
        pump(3)
        gpsFix(31.9039)
        pump(3)
        assertThat(got.map { it.latitude }).containsExactly(31.9038, 31.9039).inOrder()
        assertThat(got.last().timeMs).isGreaterThan(got.first().timeMs)
    }

    @Test
    fun aFixThatComesAfterFiveMinutes_isStillDelivered() {
        val source = GpsLocationSource(app)
        source.startClock()
        scope.launch { source.updates(SamplingRequest(1_000, 500, 0f, true)).collect { got += it } }
        pump(300)
        assertThat(got).isEmpty()
        gpsFix(31.9038)
        pump(3)
        assertThat(got).hasSize(1)
    }

    @Test
    fun leavingTheScreen_stopsListening() {
        val source = GpsLocationSource(app)
        scope.launch { source.updates(SamplingRequest(1_000, 500, 0f, true)).collect { got += it } }
        pump(2)
        assertThat(shadowOf(manager).getLocationUpdateListeners(LocationManager.GPS_PROVIDER)).isNotEmpty()
        scope.cancel()
        pump(2)
        assertThat(shadowOf(manager).getLocationUpdateListeners(LocationManager.GPS_PROVIDER)).isEmpty()
    }

    @Test
    fun nowhereKnown_staysUnknown() {
        var known: Any? = "not asked"
        scope.launch { known = GpsLocationSource(app).lastKnown() }
        pump(4)
        assertThat(known).isNull()
    }
}
