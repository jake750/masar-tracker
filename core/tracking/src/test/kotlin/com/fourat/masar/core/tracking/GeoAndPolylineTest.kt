package com.fourat.masar.core.tracking

import com.fourat.masar.core.model.LatLng
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class GeoAndPolylineTest {
    @Test fun `one degree of latitude is about 111 km`() {
        assertThat(Geo.distance(0.0, 0.0, 1.0, 0.0)).isWithin(200.0).of(111_195.0)
    }

    @Test fun `bearing east is 90 degrees`() {
        assertThat(Geo.bearing(0.0, 0.0, 0.0, 1.0)).isWithin(0.01).of(90.0)
    }

    @Test fun `local projection round trips`() {
        val p = LocalProjection(36.83, 10.23)
        val lat = 36.8412; val lon = 10.2499
        assertThat(p.toLat(p.toNorth(lat))).isWithin(1e-9).of(lat)
        assertThat(p.toLon(p.toEast(lon))).isWithin(1e-9).of(lon)
    }

    @Test fun `decodes the reference polyline from Google's documentation`() {
        val points = Polyline.decode("_p~iF~ps|U_ulLnnqC_mqNvxq`@")
        assertThat(points).hasSize(3)
        assertThat(points[0].latitude).isWithin(1e-5).of(38.5)
        assertThat(points[0].longitude).isWithin(1e-5).of(-120.2)
        assertThat(points[2].latitude).isWithin(1e-5).of(43.252)
        assertThat(points[2].longitude).isWithin(1e-5).of(-126.453)
    }

    @Test fun `encode then decode is lossless at 1e-5`() {
        val pts = listOf(LatLng(36.83456, 10.23123), LatLng(36.83501, 10.23299), LatLng(-33.9, 151.2))
        val back = Polyline.decode(Polyline.encode(pts))
        pts.zip(back).forEach { (a, b) ->
            assertThat(b.latitude).isWithin(1e-5).of(a.latitude)
            assertThat(b.longitude).isWithin(1e-5).of(a.longitude)
        }
    }

    @Test fun `simplify keeps the corners of an L and drops the straight runs`() {
        val line = (0..10).map { LatLng(36.0, 10.0 + it * 0.0001) } + (1..10).map { LatLng(36.0 + it * 0.0001, 10.001) }
        val simple = Polyline.simplify(line, 1.0)
        assertThat(simple).hasSize(3)
        assertThat(simple[1]).isEqualTo(LatLng(36.0, 10.001))
    }

    @Test fun `demo route is a real multi-kilometre loop`() {
        val sim = RouteSimulator(laps = 1.0)
        assertThat(sim.totalDistance).isWithin(150.0).of(4_425.0)
        val first = RouteSimulator.DEMO_ROUTE.first()
        val last = RouteSimulator.DEMO_ROUTE.last()
        assertThat(Geo.distance(first.latitude, first.longitude, last.latitude, last.longitude)).isLessThan(30.0)
    }
}
