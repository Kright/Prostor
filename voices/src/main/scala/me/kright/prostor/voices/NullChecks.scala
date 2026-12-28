package me.kright.prostor.voices

private[voices] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
