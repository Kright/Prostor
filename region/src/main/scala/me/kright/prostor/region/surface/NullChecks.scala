package me.kright.prostor.region.surface

private[surface] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
