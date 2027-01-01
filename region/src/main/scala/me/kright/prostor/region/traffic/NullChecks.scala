package me.kright.prostor.region.traffic

private[traffic] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
