package com.fourat.masar.core.designsystem.format

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em
import com.fourat.masar.core.designsystem.theme.PlexFamily

private val ArabicRun = Regex("[\\u0600-\\u06FF]+")

/**
 * The numeral font has no Arabic letters, so the unit in "6.4 كم" or "1س 34د" fell back to
 * whatever the phone ships. This sets those letters in the app's own Arabic face, a little smaller
 * so they sit beside the tall digits.
 */
fun numerals(text: String): AnnotatedString = buildAnnotatedString {
    var at = 0
    for (run in ArabicRun.findAll(text)) {
        append(text.substring(at, run.range.first))
        withStyle(SpanStyle(fontFamily = PlexFamily, fontSize = 0.72.em)) { append(run.value) }
        at = run.range.last + 1
    }
    append(text.substring(at))
}
