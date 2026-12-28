package me.kright.prostor.examples.landscape

import me.kright.gametools.mathutil.MathUtil.smoothStep
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.nature.{Bridge, Land, Lands, Road, RoadTilt}

import scala.collection.immutable.ArraySeq

object Island {
  private val hills = Lands.island(half = 2500, high = 480, seed = 7)

  /** 5 km from shore to shore, with an arm of the sea in the meadows of its middle and a road around them that goes over it */
  val land: Land = Land(wild, water = 0).withRoads(Road.asphalt(
    Array(200.0 -> 268.0, 0.0 -> 262.0, -170.0 -> 440.0, -420.0 -> 420.0, -530.0 -> 130.0, -330.0 -> -230.0, 60.0 -> -380.0, 420.0 -> -330.0, 590.0 -> -120.0, 600.0 -> 90.0, 520.0 -> 195.0, 430.0 -> 255.0)
      .map((x, z) => Pga3dPoint(x, 0, z)),
    isClosed = true, tilt = RoadTilt.forSpeed(25, most = 0.12), bridges = ArraySeq(Bridge(Pga3dPoint(318, 0, 280), Pga3dPoint(420, 0, 260)))))

  private def wild(x: Double, z: Double): Double = {
    val aside = Math.abs(x - 335 - 45 * Math.sin(z / 140))
    val ofInlet = (1 - smoothStep(14, 60, aside)) * smoothStep(-420, -300, z) * (1 - smoothStep(480, 620, z))
    val height = hills(x, z)
    height + (-6 - height) * ofInlet
  }
}
