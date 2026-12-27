package me.kright.prostor.examples.drift

private[drift] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
