package me.kright.prostor.light

private[light] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
