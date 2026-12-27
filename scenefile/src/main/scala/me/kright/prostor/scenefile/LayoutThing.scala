package me.kright.prostor.scenefile

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.scenefile.LayoutJson.given
import me.kright.prostor.model.Placement

/** What stands in the world. Its numbers are kept as they are given; [[moved]] rounds: metres to 0.1 mm, radians to 1e-5, the scale to six digits.
 *
 * @param model null: a shape, a lamp, or a place
 * @param shape null: something else. Its size is its own, so it has no `scale`
 * @param yaw   radians, as the others, as of `Placement.at`
 * @param group a label and nothing more: "yard/lights"
 * @param own   of the program: kept, written and given back
 * @param lamp  that shines along its +z; null: something else. It has no `node`, and no `scale` */
final case class LayoutThing(name: String,
                             model: String | Null = null,
                             at: Pga3dPoint,
                             yaw: Double = 0,
                             pitch: Double = 0,
                             bank: Double = 0,
                             scale: Double = 1,
                             group: String | Null = null,
                             own: JsonText | Null = null,
                             shape: LayoutShape | Null = null,
                             lamp: LayoutLamp | Null = null) extends LayoutLine derives CanEqual {
  LayoutChecks.check(!name.isBlank)("a thing without a name")
  LayoutChecks.check(LayoutChecks.isNear(at))(s"$this is to stand at $at: a place is finite, within 2^31 m of zero")
  LayoutChecks.check(LayoutChecks.isFinite(yaw + pitch + bank))(s"$this is turned by yaw $yaw, pitch $pitch, bank $bank: radians are finite")
  LayoutChecks.check(LayoutChecks.isAboveZero(scale))(s"the scale of $this is $scale, not above 0")

  LayoutChecks.check(model == null || shape == null)(s"$this is of the model '$model' and a ${shape.nn.word}: leave one of them")
  LayoutChecks.check(shape == null || scale == 1)(s"$this is a ${shape.nn.word} and has the scale $scale: a shape has a size alone")
  LayoutChecks.check(lamp == null || (model == null && shape == null))(s"$this is a lamp and ${if (model != null) s"of the model '$model'" else s"a ${shape.nn.word}"}: leave one of them, and give the lamp a line of its own")
  LayoutChecks.check(lamp == null || scale == 1)(s"$this is a lamp and has the scale $scale: how bright it is and how wide say `candela` and `outer`")
  LayoutChecks.check(lamp == null || lamp.node == null)(s"$this is a lamp at the node '${lamp.nn.node}': only one of a model has a node")

  /** Nothing to be seen: for the program, a start, a trigger. */
  def isPlace: Boolean = model == null && shape == null && lamp == null

  def place: Placement = Placement.at(at.x, at.y, at.z, yaw, scale, pitch, bank)

  /** A number that changes by less than the rounding stays: a drag along x leaves all others alone. A shape becomes larger by the scale of `to`, and is of the scale 1 again; to a lamp the scale does nothing. */
  def moved(to: Placement): LayoutThing = {
    val (before, origin) = (place, to.pose.origin)
    val (body, isShape) = (shape, shape != null)
    val put = copy(shape = if (body == null) null else body.resized(body.size * to.scale), at = Pga3dPoint(LayoutRounding.metres(at.x, origin.x), LayoutRounding.metres(at.y, origin.y), LayoutRounding.metres(at.z, origin.z)),
      scale = if (isShape || lamp != null) 1 else LayoutRounding.scale(scale, to.scale))
    val moved = if (LayoutRounding.isTurnSame(before.pose, to.pose)) put else {
      val angles = to.angles
      put.copy(yaw = LayoutRounding.radians(angles.yaw), pitch = LayoutRounding.radians(angles.pitch), bank = LayoutRounding.radians(angles.bank))
    }
    if (moved == this) this else moved
  }

  protected override def write: String = LayoutJson.write(this)

  override def toString: String = s"the thing '$name'"
}


object LayoutThing {
  given CanEqual[LayoutThing | Null, Null] = CanEqual.derived

  /** rounded as by [[LayoutThing.moved]] */
  def apply(name: String, model: String | Null, place: Placement): LayoutThing = new LayoutThing(name, model, at = Pga3dPoint(0, 0, 0)).moved(place)

  /** the same */
  def apply(name: String, shape: LayoutShape, place: Placement): LayoutThing = new LayoutThing(name, shape = shape, at = Pga3dPoint(0, 0, 0)).moved(place)

  /** the same */
  def apply(name: String, lamp: LayoutLamp, place: Placement): LayoutThing = new LayoutThing(name, lamp = lamp, at = Pga3dPoint(0, 0, 0)).moved(place)
}
