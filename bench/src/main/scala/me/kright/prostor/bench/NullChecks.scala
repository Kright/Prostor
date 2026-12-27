package me.kright.prostor.bench

private[bench] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
