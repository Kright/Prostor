package me.kright.prostor.tracks

private[tracks] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
