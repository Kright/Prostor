package me.kright.prostor.imgui

private[imgui] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
