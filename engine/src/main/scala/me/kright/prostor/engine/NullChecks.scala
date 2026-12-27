package me.kright.prostor.engine

private[engine] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
