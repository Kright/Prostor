package me.kright.prostor.osm

private[osm] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
