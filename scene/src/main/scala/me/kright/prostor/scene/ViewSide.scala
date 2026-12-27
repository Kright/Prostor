package me.kright.prostor.scene

/** A side of a view, in the order of the planes of a [[CullView]].
 *
 * @param text goes on after "3 m" */
enum ViewSide(val text: String) derives CanEqual {
  case Left extends ViewSide("beyond the left side")
  case Right extends ViewSide("beyond the right side")
  case Bottom extends ViewSide("below the bottom side")
  case Top extends ViewSide("above the top side")
  case Near extends ViewSide("behind the near plane")
}
