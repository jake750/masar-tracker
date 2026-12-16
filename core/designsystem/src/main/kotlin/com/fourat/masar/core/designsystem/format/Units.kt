package com.fourat.masar.core.designsystem.format

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import com.fourat.masar.core.designsystem.R
import com.fourat.masar.core.designsystem.theme.MasarTheme
import com.fourat.masar.core.model.Sport
import com.fourat.masar.core.model.UnitSystem

@Composable @ReadOnlyComposable
fun distanceUnit(units: UnitSystem = MasarTheme.units) =
    stringResource(if (units == UnitSystem.METRIC) R.string.unit_km else R.string.unit_mi)

@Composable @ReadOnlyComposable
fun elevationUnit(units: UnitSystem = MasarTheme.units) =
    stringResource(if (units == UnitSystem.METRIC) R.string.unit_m else R.string.unit_ft)

@Composable @ReadOnlyComposable
fun speedUnit(sport: Sport, units: UnitSystem = MasarTheme.units) = when {
    sport.showsPace && units == UnitSystem.METRIC -> stringResource(R.string.unit_pace_km)
    sport.showsPace -> stringResource(R.string.unit_pace_mi)
    units == UnitSystem.METRIC -> stringResource(R.string.unit_kmh)
    else -> stringResource(R.string.unit_mph)
}

@Composable @ReadOnlyComposable
fun speedLabel(sport: Sport, average: Boolean = false) = stringResource(
    when {
        sport.showsPace && average -> R.string.metric_avg_pace
        sport.showsPace -> R.string.metric_pace
        average -> R.string.metric_avg_speed
        else -> R.string.metric_speed
    },
)

@Composable @ReadOnlyComposable
fun sportName(sport: Sport) = stringResource(
    when (sport) {
        Sport.RUN -> R.string.sport_run
        Sport.RIDE -> R.string.sport_ride
        Sport.WALK -> R.string.sport_walk
    },
)
