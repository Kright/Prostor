package me.kright.prostor.nature.water

private[water] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
