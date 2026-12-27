package me.kright.prostor.natives

private[natives] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
