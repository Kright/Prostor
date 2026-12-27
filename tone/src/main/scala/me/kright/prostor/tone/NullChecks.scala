package me.kright.prostor.tone

private[tone] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
