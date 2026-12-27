package me.kright.prostor.text

private[text] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
