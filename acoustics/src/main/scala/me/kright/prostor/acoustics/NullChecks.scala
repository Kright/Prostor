package me.kright.prostor.acoustics

private[acoustics] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
