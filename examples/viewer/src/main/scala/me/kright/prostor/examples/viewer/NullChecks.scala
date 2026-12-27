package me.kright.prostor.examples.viewer

private[viewer] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
