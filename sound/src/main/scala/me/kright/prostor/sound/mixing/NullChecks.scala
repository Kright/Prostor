package me.kright.prostor.sound.mixing

private[mixing] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
