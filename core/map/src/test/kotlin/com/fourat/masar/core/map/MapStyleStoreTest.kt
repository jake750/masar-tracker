package com.fourat.masar.core.map

import com.google.common.truth.Truth.assertThat
import java.io.File
import java.io.IOException
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The map never waits for the internet: it starts from what is on the phone and keeps trying. */
class MapStyleStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val url = "https://tiles.example/styles/liberty"
    private val style = """{"version":8,"layers":[]}"""
    private fun dir() = File(folder.root, "map-styles")

    @Test fun `without internet there is no style, and no wait for one`() = runTest {
        val store = MapStyleStore(dir()) { throw IOException("offline") }
        assertThat(store.stored(url)).isNull()
        assertThat(store.tryFetch(url)).isNull()
        assertThat(store.stored(url)).isNull()
    }

    @Test fun `once downloaded it is there without internet`() = runTest {
        assertThat(MapStyleStore(dir()) { style }.fetch(url)).isEqualTo(style)
        val offline = MapStyleStore(dir()) { throw IOException("offline") }
        assertThat(offline.stored(url)).isEqualTo(style)
        assertThat(offline.isOld(url)).isFalse()
        assertThat(offline.isOld(url, nowMs = System.currentTimeMillis() + 30L * 24 * 3_600_000)).isTrue()
    }

    @Test fun `keeps trying until the internet comes back`() = runTest {
        var tries = 0
        val store = MapStyleStore(dir()) { if (++tries < 4) throw IOException("offline") else style }
        assertThat(store.fetch(url)).isEqualTo(style)
        assertThat(tries).isEqualTo(4)
        assertThat(currentTime).isEqualTo(5_000 + 10_000 + 20_000)
    }

    @Test fun `the sign-in page of a public Wi-Fi is not taken for a map`() = runTest {
        val store = MapStyleStore(dir()) { "<html>Please sign in</html>" }
        assertThat(store.tryFetch(url)).isNull()
        assertThat(store.stored(url)).isNull()
    }
}
