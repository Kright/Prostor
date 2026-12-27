package me.kright.prostor.scene

private[scene] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
