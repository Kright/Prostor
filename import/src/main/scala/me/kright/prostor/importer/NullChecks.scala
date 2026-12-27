package me.kright.prostor.importer

private[importer] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
