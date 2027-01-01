package me.kright.prostor.scenery.green

import me.kright.prostor.region.AreaKind


private[green] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived

/** the ground of a place is told or not */
private[green] given CanEqual[AreaKind | Null, AreaKind | Null] = CanEqual.derived
