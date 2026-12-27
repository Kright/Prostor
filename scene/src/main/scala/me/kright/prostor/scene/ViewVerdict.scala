package me.kright.prostor.scene


/** What has become of something in a view.
 *
 * @param isDrawn there are commands for it, if it is not left out as [[Covered]] */
enum ViewVerdict(val isDrawn: Boolean) derives CanEqual {
  /** some of it is on the screen before all else that the scene has */
  case Seen extends ViewVerdict(isDrawn = true)
  /** nobody has looked whether it is behind something: in a mirror, and for a marking */
  case Drawn extends ViewVerdict(isDrawn = true)
  /** all of it that is on the screen is behind other things of the scene; with [[Scene.skipsCovered]] it may not be drawn */
  case Covered extends ViewVerdict(isDrawn = true)
  /** alone on the screen it would leave no pixel: it faces away, is one hole, is too thin, or only the ball around it is there */
  case Pixelless extends ViewVerdict(isDrawn = true)
  /** for the glare: beyond the screen, or behind the frame of a monitor */
  case OffScreen extends ViewVerdict(isDrawn = true)
  /** @param metres to the view */
  case Beyond(side: ViewSide, metres: Double) extends ViewVerdict(isDrawn = false)
  /** It is farther than its end.
   *
   * @param by the node whose [[NodeLod]] says it: `end`, or `distances` where its children are versions */
  case Ended(by: SceneNode, end: Double) extends ViewVerdict(isDrawn = false)
  /** It is nearer than its begin.
   *
   * @param by    as of [[Ended]]
   * @param begin infinite for what no distance shows: a version more than there are distances */
  case NotBegun(by: SceneNode, begin: Double) extends ViewVerdict(isDrawn = false)
  /** @param by the node whose [[Scene.seenIn]] leaves out such views */
  case NotForKind(by: SceneNode) extends ViewVerdict(isDrawn = false)
}
