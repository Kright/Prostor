package me.kright.prostor.scenery.around

private[around] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
