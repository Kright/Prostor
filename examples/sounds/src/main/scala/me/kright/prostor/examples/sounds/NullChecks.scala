package me.kright.prostor.examples.sounds

private[sounds] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
