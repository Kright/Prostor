package me.kright.prostor.scenery.streets

private[streets] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
