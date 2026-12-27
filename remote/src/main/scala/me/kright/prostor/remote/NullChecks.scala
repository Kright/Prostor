package me.kright.prostor.remote

private[remote] given nullChecks: [T] => CanEqual[T | Null, Null] = CanEqual.derived

/** where there may be none too */
private[remote] given textChecks: CanEqual[String | Null, String | Null] = CanEqual.derived
