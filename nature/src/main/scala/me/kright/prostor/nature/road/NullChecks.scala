package me.kright.prostor.nature.road

private[road] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
