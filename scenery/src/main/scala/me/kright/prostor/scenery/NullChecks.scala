package me.kright.prostor.scenery

private[scenery] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
