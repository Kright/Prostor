package me.kright.prostor.examples

private[examples] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
