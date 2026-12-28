package me.kright.prostor.examples.landscape

private[landscape] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
