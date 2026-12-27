package me.kright.prostor.glfw

private[glfw] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
