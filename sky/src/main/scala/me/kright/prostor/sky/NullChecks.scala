package me.kright.prostor.sky

private[sky] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
