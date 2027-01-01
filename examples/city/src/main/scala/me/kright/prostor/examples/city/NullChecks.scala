package me.kright.prostor.examples.city

private[city] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
