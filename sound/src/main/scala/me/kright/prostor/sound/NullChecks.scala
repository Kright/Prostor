package me.kright.prostor.sound

private[sound] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
