package me.kright.prostor.nature.scatter

/** All that stands in a square of the world; never changed. */
private[nature] final class ScatterBlock[T](val column: Int, val row: Int, val things: Array[T])
