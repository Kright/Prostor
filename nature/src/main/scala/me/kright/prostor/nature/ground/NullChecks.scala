package me.kright.prostor.nature.ground

private[ground] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
