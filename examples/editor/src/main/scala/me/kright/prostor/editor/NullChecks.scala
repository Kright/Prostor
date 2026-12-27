package me.kright.prostor.editor

private[editor] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
