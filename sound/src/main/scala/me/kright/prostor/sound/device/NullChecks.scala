package me.kright.prostor.sound.device

private[device] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
