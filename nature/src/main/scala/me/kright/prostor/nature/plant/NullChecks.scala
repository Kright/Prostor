package me.kright.prostor.nature.plant

private[plant] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
