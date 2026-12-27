package me.kright.prostor.view

/** Light that comes from a direction, cd/m² in the linear primaries of Rec. 709. */
final case class Radiance(r: Double, g: Double, b: Double) derives CanEqual
