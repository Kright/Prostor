package me.kright.prostor.scenery.houses

/** What the direction in which a [[HouseCode]] lies is counted from: it turns with the thing that has it. */
enum HouseCodeFrame derives CanEqual {
  /** x, y and z of the world: cells are never turned */
  case World
  /** the normal of a flat wall and what is up in it, so the house may be turned about y */
  case Wall
  /** the height of the direction alone, for a level or a round roof has no other; it tells the surface, and roofs need no more */
  case Roof
}
