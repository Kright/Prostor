package me.kright.prostor.scenefile

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.SolidShape

import scala.collection.immutable.ArraySeq

/** The fields of a [[LayoutThing]] in its line: a shape is told by the name of the field that has its size. */
private final case class ThingLine(thing: String,
                                   model: String | Null = null,
                                   box: Pga3dVector | Null = null,
                                   ramp: Pga3dVector | Null = null,
                                   cylinder: Pga3dVector | Null = null,
                                   cone: Pga3dVector | Null = null,
                                   ball: Pga3dVector | Null = null,
                                   lamp: LayoutLamp | Null = null,
                                   material: LayoutMaterial = LayoutMaterial.none,
                                   grid: Boolean = false,
                                   at: Pga3dPoint,
                                   yaw: Double = 0,
                                   pitch: Double = 0,
                                   bank: Double = 0,
                                   scale: Double = 1,
                                   group: String | Null = null,
                                   own: JsonText | Null = null) {
  def toThing: LayoutThing = LayoutThing(thing, model, at, yaw, pitch, bank, scale, group, own, shape, lamp)

  private def shape: LayoutShape | Null = {
    var found: LayoutShape | Null = null

    def take(kind: SolidShape, size: Pga3dVector | Null): Unit = if (size != null) {
      val before = found
      val next = LayoutShape(kind, size, material, grid)
      LayoutChecks.check(before == null)(s"the thing '$thing' is a ${before.nn.word} and a ${next.word}: leave one of them")
      found = next
    }

    take(SolidShape.Box, box)
    take(SolidShape.Ramp, ramp)
    take(SolidShape.Cylinder, cylinder)
    take(SolidShape.Cone, cone)
    take(SolidShape.Ball, ball)
    LayoutChecks.check(found != null || (material == LayoutMaterial.none && !grid))(s"the thing '$thing' has a material or a grid and no shape: those of a model are in the line of the model")
    found
  }
}


private object ThingLine {
  def of(thing: LayoutThing): ThingLine = {
    val shape = thing.shape
    val line = ThingLine(thing.name, thing.model, at = thing.at, yaw = thing.yaw, pitch = thing.pitch, bank = thing.bank, scale = thing.scale, group = thing.group, own = thing.own, lamp = thing.lamp)
    if (shape == null) line else {
      val dressed = line.copy(material = shape.material, grid = shape.hasGrid)
      shape.kind match {
        case SolidShape.Box => dressed.copy(box = shape.size)
        case SolidShape.Ramp => dressed.copy(ramp = shape.size)
        case SolidShape.Cylinder => dressed.copy(cylinder = shape.size)
        case SolidShape.Cone => dressed.copy(cone = shape.size)
        case SolidShape.Ball => dressed.copy(ball = shape.size)
      }
    }
  }
}
