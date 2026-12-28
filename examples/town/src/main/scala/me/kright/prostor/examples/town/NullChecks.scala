package me.kright.prostor.examples.town

private[town] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
