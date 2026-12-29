package com.fourat.masar.core.map

import com.fourat.masar.core.model.LatLng
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Review fix 21: the route map breaks at pauses and colours the line finely by speed. */
class RoutePiecesTest {
    // Two 1 km stretches 500 m apart (a tunnel or a manual pause while walking).
    private val first = (0..100).map { LatLng(36.80 + it * 0.00009, 10.18) }
    private val second = (0..100).map { LatLng(36.8135 + it * 0.00009, 10.18) }
    private val points = first + second
    private val segments = List(first.size) { 0 } + List(second.size) { 1 }

    @Test fun `no line is drawn across a segment gap`() {
        val pieces = routePieces(points, segments, speeds = null)
        assertThat(pieces).hasSize(2)
        assertThat(drawnLength(points, pieces)).isWithin(20.0).of(2_000.0)
        assertThat(pieces.none { it.from <= first.lastIndex && it.to > first.lastIndex }).isTrue()
    }

    @Test fun `speed colouring uses many small pieces and keeps the line continuous`() {
        val speeds = points.indices.map { if (it < 150) 2.5 else 4.5 }
        val pieces = routePieces(points, segments, speeds, maxPieces = 50)
        assertThat(pieces.size).isAtLeast(40)
        // Consecutive pieces inside a segment share their joining point.
        pieces.zipWithNext().filter { (a, b) -> segments[a.to] == segments[b.from] }.forEach { (a, b) -> assertThat(b.from).isEqualTo(a.to) }
        val slowEnd = pieces.first().speedFraction!!
        val fastEnd = pieces.last().speedFraction!!
        assertThat(fastEnd).isGreaterThan(slowEnd)
    }

    @Test fun `each gap joins the two points around it`() {
        assertThat(routeGaps(points, segments)).containsExactly(first.lastIndex)
        assertThat(routeGaps(first, List(first.size) { 0 })).isEmpty()
        assertThat(routeGaps(points, null)).isEmpty()
        assertThat(routeGaps(emptyList(), emptyList())).isEmpty()
    }

    @Test fun `a route without segments or speeds is one piece`() {
        assertThat(routePieces(first, null, null)).containsExactly(RoutePiece(0, first.lastIndex, null))
        assertThat(routePieces(first.take(1), null, null)).isEmpty()
    }
}
