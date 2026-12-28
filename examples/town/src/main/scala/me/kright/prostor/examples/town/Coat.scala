package me.kright.prostor.examples.town

import me.kright.prostor.model.LinearColor

/** What a surface of a house is made of: `FacadeMaterial` draws each in its own way. */
enum Finish derives CanEqual {
  case Plaster, Ashlar, Stone, Paint, Slats, Flowers, Brick, Iron
}

final case class Coat(color: LinearColor, finish: Finish) derives CanEqual
