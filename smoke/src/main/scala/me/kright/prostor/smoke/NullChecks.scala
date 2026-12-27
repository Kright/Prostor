package me.kright.prostor.smoke

private[smoke] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
