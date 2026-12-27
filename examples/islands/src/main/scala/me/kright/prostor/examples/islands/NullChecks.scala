package me.kright.prostor.examples.islands

private[islands] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
