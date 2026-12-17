package com.fourat.masar.feature.activities

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import com.fourat.masar.core.designsystem.format.Formatters
import com.fourat.masar.core.model.RecordKind
import com.fourat.masar.core.model.UnitSystem

@Composable @ReadOnlyComposable
fun recordName(kind: RecordKind): String = stringResource(
    when (kind) {
        RecordKind.RUN_1K -> R.string.record_run_1k
        RecordKind.RUN_5K -> R.string.record_run_5k
        RecordKind.RUN_10K -> R.string.record_run_10k
        RecordKind.RUN_HALF -> R.string.record_run_half
        RecordKind.RUN_LONGEST -> R.string.record_run_longest
        RecordKind.RIDE_10K -> R.string.record_ride_10k
        RecordKind.RIDE_40K -> R.string.record_ride_40k
        RecordKind.RIDE_LONGEST -> R.string.record_ride_longest
        RecordKind.RIDE_CLIMB -> R.string.record_ride_climb
        RecordKind.WALK_LONGEST -> R.string.record_walk_longest
    },
)

/** Value text for a record: a time for best efforts, a distance or climb otherwise. */
fun recordValue(kind: RecordKind, value: Double, units: UnitSystem, distanceUnit: String, elevationUnit: String): String = when {
    kind.isBestEffort -> Formatters.duration(value.toLong())
    kind == RecordKind.RIDE_CLIMB -> Formatters.elevation(value, units) + " " + elevationUnit
    else -> Formatters.distance(value, units) + " " + distanceUnit
}
