package me.kright.prostor.scenefile

private[scenefile] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
