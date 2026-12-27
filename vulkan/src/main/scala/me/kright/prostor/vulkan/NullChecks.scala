package me.kright.prostor.vulkan

private[vulkan] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived
