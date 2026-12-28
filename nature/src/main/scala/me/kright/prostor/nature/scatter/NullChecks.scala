package me.kright.prostor.nature.scatter

private[scatter] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
