package me.kright.prostor.model

import me.kright.gametools.flatarray.FlatDoubleSerializer

/** A place in an image: (0, 0) is its top left corner, (1, 1) the bottom right one. */
final case class Uv(u: Double, v: Double) derives CanEqual, FlatDoubleSerializer
