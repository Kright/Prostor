package me.kright.prostor.raytracing

private[raytracing] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
