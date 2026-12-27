package me.kright.prostor.loading

private[loading] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
