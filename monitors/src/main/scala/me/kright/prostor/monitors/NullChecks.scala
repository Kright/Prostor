package me.kright.prostor.monitors

private[monitors] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
