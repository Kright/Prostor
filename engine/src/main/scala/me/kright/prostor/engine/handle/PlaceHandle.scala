package me.kright.prostor.engine.handle

/** One of the [[PlaceHandles]]: an arrow, a square between two arrows, a ring around an arrow, the cube in the middle; a ball on a side of a thing that has a size, those of the
 * sides at the greater x, y and z first; the ball at the edge of a cone. `Stretch` is of the keys alone: along one axis, then across the two others. */
enum PlaceHandle {
  case MoveX, MoveY, MoveZ, MoveYZ, MoveZX, MoveXY, TurnX, TurnY, TurnZ, StretchX, StretchY, StretchZ, StretchYZ, StretchZX, StretchXY, PullX, PullY, PullZ, PullLessX, PullLessY, PullLessZ, OpenCone, Scale

  def isArrow: Boolean = ordinal < 3

  def isSquare: Boolean = ordinal >= 3 && ordinal < 6

  def isRing: Boolean = ordinal >= 6 && ordinal < 9

  def isStretch: Boolean = ordinal >= 9 && ordinal < 15

  /** takes one side of the thing, and the other stays */
  def isPull: Boolean = ordinal >= 15 && ordinal < 21

  /** 0 to 2: along an arrow, across a square, around which a ring turns; of the cube and the cone it says nothing */
  private[engine] def axis: Int = ordinal % 3

  /** its amount is times, and not metres or radians */
  private[engine] def isTimes: Boolean = isStretch || this == PlaceHandle.Scale

  /** across an axis and not along it */
  private[engine] def isPlaneStretch: Boolean = ordinal >= 12 && ordinal < 15

  /** what it does is seen by the size alone, or by that too */
  private[engine] def isOfSize: Boolean = isStretch || isPull || this == PlaceHandle.OpenCone

  /** the side is at the lesser end of the axis */
  private[engine] def isLess: Boolean = ordinal >= 18 && ordinal < 21
}


object PlaceHandle {
  /** with the null of [[PlaceHandles.handle]] too */
  given CanEqual[PlaceHandle | Null, PlaceHandle | Null] = CanEqual.derived

  private val all = PlaceHandle.values

  private[engine] val count: Int = all.length

  private[engine] def at(ordinal: Int): PlaceHandle = all(ordinal)
}
