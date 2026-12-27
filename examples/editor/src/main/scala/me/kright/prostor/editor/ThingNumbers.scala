package me.kright.prostor.editor

import imgui.ImGui
import me.kright.gametools.mathutil.SrgbCurve
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.scenefile.{Layout, LayoutLamp, LayoutShape, LayoutThing}
import me.kright.prostor.model.LinearColor

import scala.collection.immutable.ArraySeq

/** The place, the turn and the size of a thing, the look of a shape and the light of a lamp, to be dragged or typed. */
private[editor] final class ThingNumbers(scene: EditedScene, chosen: ChosenThings, numbers: PanelNumbers, lamps: LampNumbers) {
  private val color = new Array[Float](3)
  /** a number is given to all that is chosen, those of a shape to the shapes among it, those of a lamp to the lamps */
  var isForAll = false

  /** within a window of ImGui */
  def draw(thing: LayoutThing): Unit = {
    val at = thing.at
    metres("x", at.x, _.at.x)((thing, x) => thing.copy(at = Pga3dPoint(x, thing.at.y, thing.at.z)))
    metres("y, up", at.y, _.at.y)((thing, y) => thing.copy(at = Pga3dPoint(thing.at.x, y, thing.at.z)))
    metres("z", at.z, _.at.z)((thing, z) => thing.copy(at = Pga3dPoint(thing.at.x, thing.at.y, z)))
    degrees("yaw", thing.yaw, _.yaw)((thing, yaw) => thing.copy(yaw = yaw))
    degrees("pitch", thing.pitch, _.pitch)((thing, pitch) => thing.copy(pitch = pitch))
    degrees("bank", thing.bank, _.bank)((thing, bank) => thing.copy(bank = bank))
    val (shape, lamp) = (thing.shape, thing.lamp)
    if (shape != null) draw(shape)
    else if (lamp != null) lamps.draw(lamp, changing.flatMap(name => Option(scene.standing.layout.thing(name).lamp)), whose)(change => changed(ofLamp(_)(change)))
    else if (!thing.isPlace) number("scale", thing.scale, speed = 0.005, "%.3f", _.scale) { (thing, scale) =>
      if (thing.shape != null || thing.lamp != null) thing else thing.copy(scale = Math.max(PanelNumbers.rounded(scale, 1e6), ThingNumbers.leastScale))
    }
    if (chosen.names.size > 1 && ImGui.checkbox(s"a number is for all ${chosen.names.size}", isForAll)) isForAll = !isForAll
  }

  private def draw(shape: LayoutShape): Unit = {
    val (size, look) = (shape.size, shape.look)
    side("width", size.x, _.size.x)((size, width) => Pga3dVector(width, size.y, size.z))
    side("height", size.y, _.size.y)((size, height) => Pga3dVector(size.x, height, size.z))
    side("depth", size.z, _.size.z)((size, depth) => Pga3dVector(size.x, size.y, depth))

    val base = look.baseColor
    color(0) = SrgbCurve.fromLinear(base.r).toFloat
    color(1) = SrgbCurve.fromLinear(base.g).toFloat
    color(2) = SrgbCurve.fromLinear(base.b).toFloat
    val isPainted = ImGui.colorEdit3("colour", color)
    numbers.follow(s"colour of $whose", isPainted) {
      changed(ofShape(_)(shape => shape.copy(material = shape.material.copy(color = LinearColor(ThingNumbers.lightOf(color(0)), ThingNumbers.lightOf(color(1)), ThingNumbers.lightOf(color(2)))))))
    }
    share("roughness", look.roughness, _.look.roughness)((shape, roughness) => shape.copy(material = shape.material.copy(roughness = roughness)))
    share("metal", look.metallic, _.look.metallic)((shape, metallic) => shape.copy(material = shape.material.copy(metallic = metallic)))
    if (ImGui.checkbox("grid of metres", shape.hasGrid)) numbers.put(s"grid of $whose", changed(ofShape(_)(_.copy(hasGrid = !shape.hasGrid))))
  }

  /** @param of null for a thing that has no such number */
  private def number(name: String, now: Double, speed: Double, format: String, of: LayoutThing => Double | Null)(change: (LayoutThing, Double) => LayoutThing): Unit = {
    val isMixed = changing.exists { name =>
      val its = of(scene.standing.layout.thing(name))
      its != null && its != now
    }
    numbers.number(name, now, speed, format, whose, isMixed)(value => changed(change(_, value)))
  }

  private def degrees(name: String, radians: Double, of: LayoutThing => Double)(change: (LayoutThing, Double) => LayoutThing): Unit =
    number(name, Math.toDegrees(radians), speed = 0.5, "%.1f°", thing => Math.toDegrees(of(thing)))((thing, value) => change(thing, PanelNumbers.rounded(Math.toRadians(value), 1e5)))

  private def metres(name: String, now: Double, of: LayoutThing => Double | Null)(change: (LayoutThing, Double) => LayoutThing): Unit =
    number(name, now, speed = 0.01, "%.3f m", of)((thing, value) => change(thing, PanelNumbers.rounded(value, 1e4)))

  private def side(name: String, now: Double, of: LayoutShape => Double)(change: (Pga3dVector, Double) => Pga3dVector): Unit =
    metres(name, now, ofShapes(of))((thing, metres) => ofShape(thing)(shape => shape.copy(size = change(shape.size, Math.max(metres, ThingNumbers.leastSide)))))

  private def share(name: String, now: Double, of: LayoutShape => Double)(change: (LayoutShape, Double) => LayoutShape): Unit =
    number(name, now, speed = 0.005, "%.2f", ofShapes(of))((thing, value) => ofShape(thing)(change(_, Math.clamp(PanelNumbers.rounded(value, 1e3), 0.0, 1.0))))

  private def ofShapes(of: LayoutShape => Double)(thing: LayoutThing): Double | Null = {
    val shape = thing.shape
    if (shape == null) null else of(shape)
  }

  private def changed(change: LayoutThing => LayoutThing): Layout = changing.foldLeft(scene.layout)((layout, name) => layout.withThing(change(layout.thing(name))))

  private def ofShape(thing: LayoutThing)(change: LayoutShape => LayoutShape): LayoutThing = {
    val shape = thing.shape
    if (shape == null) thing else thing.copy(shape = change(shape))
  }

  private def ofLamp(thing: LayoutThing)(change: LayoutLamp => LayoutLamp): LayoutThing = {
    val lamp = thing.lamp
    if (lamp == null) thing else thing.copy(lamp = change(lamp))
  }

  /** whose numbers a field changes */
  private def changing: ArraySeq[String] = if (isOfAll) chosen.names else chosen.names.takeRight(1)

  private def isOfAll: Boolean = isForAll && chosen.names.size > 1

  private def whose: String = if (isOfAll) chosen.toString else chosen.active.nn
}


private object ThingNumbers {
  private inline val leastScale = 1e-3
  /** metres */
  private inline val leastSide = 1e-3

  private def lightOf(srgb: Float): Double = PanelNumbers.rounded(SrgbCurve.toLinear(srgb), 1e4)
}
