package me.kright.prostor.nature.grass

private[nature] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
