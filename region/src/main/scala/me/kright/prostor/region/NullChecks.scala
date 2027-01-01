package me.kright.prostor.region

private[region] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
