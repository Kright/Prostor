package me.kright.prostor.region.site

private[site] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
