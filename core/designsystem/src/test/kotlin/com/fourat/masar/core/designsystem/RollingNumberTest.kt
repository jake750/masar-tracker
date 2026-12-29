package com.fourat.masar.core.designsystem

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fourat.masar.core.designsystem.component.RollingNumber
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A user's screenshot showed digits cut in half: caught while they rolled. A screenshot, or a
 * glance, at any moment must show one whole number.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RollingNumberTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun ink(b: Bitmap): Int {
        var n = 0
        val row = IntArray(b.width)
        for (y in 0 until b.height) {
            b.getPixels(row, 0, b.width, 0, y, b.width, 1)
            n += row.count { it ushr 24 > 128 && (it shr 16 and 0xFF) < 128 }
        }
        return n
    }

    @Test
    fun whileADigitChanges_everyFrameShowsTheWholeNewNumber() {
        var text by mutableStateOf("0:08")
        compose.setContent {
            MasarTheme {
                Box(Modifier.size(300.dp, 160.dp).background(Color.White)) { RollingNumber(text, TextStyle(fontSize = 72.sp), Color.Black) }
            }
        }
        // Drawn by hand: captureToImage waits for a clock that this test holds still.
        fun shoot(): Int {
            val view = compose.activity.window.decorView
            val picture = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            compose.runOnUiThread { view.draw(Canvas(picture)) }
            return ink(picture)
        }
        val before = shoot()
        compose.mainClock.autoAdvance = false
        text = "0:01"
        val frames = List(20) { compose.mainClock.advanceTimeByFrame(); shoot() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val after = shoot()
        assertThat(after).isLessThan(before) // a 1 has less ink than an 8, so a mix would show
        // The first frame may still hold the old number; no frame may hold anything in between.
        val tolerance = after / 25
        frames.forEach { assertThat(kotlin.math.abs(it - after) <= tolerance || it == before).isTrue() }
        assertThat(frames.count { it == before }).isAtMost(2)
    }
}
