package me.kright.prostor.inspector

private[inspector] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived

private[inspector] given textChecks: CanEqual[String | Null, String] = CanEqual.derived
