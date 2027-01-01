package me.kright.prostor.scenery

/** What a wall is made of, for the grain and the joints that the shader draws. */
enum WallStuff derives CanEqual {
  case Plaster, Brick, Ashlar, Rubble, Panels, Sheets, Timber, Glass, Concrete, Boards
}
