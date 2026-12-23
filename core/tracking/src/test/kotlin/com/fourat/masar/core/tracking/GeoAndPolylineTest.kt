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

    @Test fun `an out-and-back route keeps its turning point when simplified`() {
        // 1 km east and back along the same road, finishing 20 m past the start.
        val proj = LocalProjection(36.83, 10.23)
        val east = (0..100).map { it * 10.0 } + (1..102).map { 1000.0 - it * 10.0 }
        val simple = Polyline.simplify(east.map { LatLng(36.83, proj.toLon(it)) }, 4.0)
        val length = simple.zipWithNext { a, b -> Geo.distance(a.latitude, a.longitude, b.latitude, b.longitude) }.sum()
        assertThat(length).isWithin(5.0).of(2020.0)
    }

    @Test fun `a very long route is simplified until it fits the thumbnail budget`() {
        val rnd = java.util.Random(5)
        val proj = LocalProjection(36.83, 10.23)
        var x = 0.0; var y = 0.0; var h = 0.0
        val ride = List(36_000) { h += rnd.nextGaussian() * 0.05; x += 7 * Math.cos(h); y += 7 * Math.sin(h); LatLng(proj.toLat(y), proj.toLon(x)) }
        val small = Polyline.simplify(ride, 4.0, maxPoints = 400)
        assertThat(small.size).isAtMost(400)
        assertThat(small.size).isGreaterThan(100)
        assertThat(small.first()).isEqualTo(ride.first())
        assertThat(small.last()).isEqualTo(ride.last())
        // A route already within the budget keeps its full detail.
        assertThat(Polyline.simplify(ride.take(500), 4.0, maxPoints = 400)).isEqualTo(Polyline.simplify(ride.take(500), 4.0))
    }

    @Test fun `a polyline cut in the middle of a point drops that point`() {
        val encoded = Polyline.encode(listOf(LatLng(36.83, 10.23), LatLng(36.84, 10.24)))
        val oneLatitude = Polyline.encode(listOf(LatLng(36.85, 0.0))).dropLast(1) // the longitude 0 is the last character
        assertThat(Polyline.decode(encoded + oneLatitude)).hasSize(2)
    }

    @Test fun `local projection works across the date line`() {
        val p = LocalProjection(-16.8, 179.999)
        assertThat(p.toEast(-179.999)).isWithin(1.0).of(Geo.distance(-16.8, 179.999, -16.8, -179.999))
        assertThat(p.toLon(p.toEast(-179.999))).isWithin(1e-9).of(-179.999)
    }

    @Test fun `demo route is a real multi-kilometre loop`() {
        val sim = RouteSimulator(laps = 1.0)
        assertThat(sim.totalDistance).isWithin(150.0).of(4_425.0)
        val first = RouteSimulator.DEMO_ROUTE.first()
        val last = RouteSimulator.DEMO_ROUTE.last()
        assertThat(Geo.distance(first.latitude, first.longitude, last.latitude, last.longitude)).isLessThan(30.0)
    }
}
