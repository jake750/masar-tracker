package com.fourat.masar.core.tracking

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import kotlin.random.Random

class KalmanFilterTest {
    private val lat0 = 36.8345
    private val lon0 = 10.2290
    private val proj = LocalProjection(lat0, lon0)

    @Test fun `standing still without Doppler speed is still smoother than raw`() =
        stationary(doppler = null, maxRatio = 0.8)

    @Test fun `standing still with Doppler zero-velocity updates pins the position`() =
        stationary(doppler = 0f, maxRatio = 0.35)

    private fun stationary(doppler: Float?, maxRatio: Double) {
        val f = KalmanLocationFilter(accelerationNoise = 0.8, maxPlausibleSpeed = 11.0)
        val rnd = Random(1)
        var rawError = 0.0
        var filteredError = 0.0
        repeat(120) { i ->
            val nx = rnd.nextGaussian() * 5
            val ny = rnd.nextGaussian() * 5
            val r = f.process(i * 1000L, proj.toLat(ny), proj.toLon(nx), 5f, doppler) as KalmanLocationFilter.Result.Accepted
            if (i >= 20) {
                rawError += kotlin.math.hypot(nx, ny)
                filteredError += Geo.distance(lat0, lon0, r.latitude, r.longitude)
            }
        }
        assertThat(filteredError).isLessThan(rawError * maxRatio)
    }

    @Test fun `tracks constant motion and estimates speed`() {
        val f = KalmanLocationFilter(accelerationNoise = 1.5, maxPlausibleSpeed = 11.0)
        var last: KalmanLocationFilter.Result.Accepted? = null
        repeat(60) { i ->
            last = f.process(i * 1000L, proj.toLat(0.0), proj.toLon(i * 3.0), 4f, 3f) as KalmanLocationFilter.Result.Accepted
        }
        assertThat(last!!.speed).isWithin(0.15).of(3.0)
    }

    @Test fun `rejects a 150 m jump that claims good accuracy`() {
        val f = KalmanLocationFilter(accelerationNoise = 1.5, maxPlausibleSpeed = 11.0)
        repeat(20) { i -> f.process(i * 1000L, proj.toLat(0.0), proj.toLon(i * 3.0), 4f) }
        val r = f.process(20_000L, proj.toLat(150.0), proj.toLon(60.0), 4f)
        assertThat(r).isEqualTo(KalmanLocationFilter.Result.Rejected(KalmanLocationFilter.RejectReason.JUMP))
        // The next normal fix is accepted.
        assertThat(f.process(21_000L, proj.toLat(0.0), proj.toLon(63.0), 4f)).isInstanceOf(KalmanLocationFilter.Result.Accepted::class.java)
    }

    @Test fun `rejects fixes worse than 40 m`() {
        val f = KalmanLocationFilter(accelerationNoise = 1.5, maxPlausibleSpeed = 11.0)
        assertThat(f.process(0, lat0, lon0, 65f)).isEqualTo(KalmanLocationFilter.Result.Rejected(KalmanLocationFilter.RejectReason.INACCURATE))
    }

    @Test fun `re-seeds after a run of consistent rejections, as when leaving a tunnel`() {
        val f = KalmanLocationFilter(accelerationNoise = 1.5, maxPlausibleSpeed = 11.0)
        repeat(10) { i -> f.process(i * 1000L, proj.toLat(0.0), proj.toLon(0.0), 4f) }
        val results = (0 until KalmanLocationFilter.RESEED_AFTER).map { k ->
            f.process(10_000L + k * 1000L, proj.toLat(500.0), proj.toLon(500.0 + k), 4f)
        }
        assertThat(results.last()).isInstanceOf(KalmanLocationFilter.Result.Accepted::class.java)
        assertThat(results.first()).isInstanceOf(KalmanLocationFilter.Result.Rejected::class.java)
    }

    private fun Random.nextGaussian(): Double {
        val u1 = nextDouble().coerceAtLeast(1e-12)
        val u2 = nextDouble()
        return kotlin.math.sqrt(-2 * kotlin.math.ln(u1)) * kotlin.math.cos(2 * Math.PI * u2)
    }
}
