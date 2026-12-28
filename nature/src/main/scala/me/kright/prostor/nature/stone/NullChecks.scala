package me.kright.prostor.nature.stone

private[stone] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
