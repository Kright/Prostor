package me.kright.prostor.sound.files

private[files] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
