package me.kright.prostor.examples.landscape

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.light.{Beam, Lamp, LampColor}
import me.kright.prostor.model.*
import me.kright.prostor.nature.{RoadBridge, RoadOutline}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** what stands along the road on both sides of the bridge: lanterns, and a rail outside the bend after it */
final class Roadside(app: ProstorApp, on: RoadBridge) {
  import Roadside.*

  private val line = on.line
  private val steel = Material("steel", baseColor = LinearColor(0.42, 0.43, 0.44), roughness = 0.5, metallic = 0.8)
  private val from = on.from - 130
  private val to = on.from + 190
  private val lanterns = line.places(every = 32, aside = railAt, from = from, to = to)
  app.build("lanterns", lanterns)(lantern)
  // the bend is to the right, so what slides goes to the left
  app.build("rail")(line.swept("rail", steel, from = from, to = on.from, aside = railAt)(RoadOutline.rail*))
  app.build("rail posts", line.places(every = 4, aside = railAt, from = from, to = on.from))(Model(SolidMesh.box("post", -0.04, -0.5, -0.06, 0.04, 0.72, 0.06), steel))

  private val lamps = ArraySeq.tabulate(lanterns.size) { i =>
    val foot = lanterns(i).pose
    val bulb = foot.origin + foot.axisX * -reach
    app.lights.add(Lamp(Beam.cone(candela = 400, inner = 0.8, outer = 1.15), LampColor.ofKelvin(2700), reach = 28), Placement.at(bulb.x, bulb.y + high - 0.2, bulb.z, pitch = -0.5 * Math.PI))
  }

  /** once a frame */
  def follow(isNight: Boolean): Unit = for (lamp <- lamps) lamp.factor = if (isNight) 1 else 0

  /** a post with an arm to the right, over the road */
  private def lantern(using Arena): Model = Model(Node("lantern", parts = ArraySeq(
    MeshPart(SolidMesh.cone("pole", radius = 0.09, toRadius = 0.05, y = -0.5, toY = high, sides = 12), steel),
    MeshPart(SolidMesh.box("arm", -reach, high - 0.08, -0.04, 0, high, 0.04), steel),
    MeshPart(SolidMesh.box("lamp", -reach - 0.3, high - 0.12, -0.12, -reach + 0.3, high - 0.02, 0.12), steel))))
}


object Roadside {
  /** metres from the middle of the road, on the border of the bridge too */
  private inline val railAt = 4.08
  private inline val high = 7.0
  /** metres of the arm */
  private inline val reach = 1.6
}
