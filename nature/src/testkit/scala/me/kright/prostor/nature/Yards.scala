package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint

import scala.collection.immutable.ArraySeq

/** Hills beside a lake with two [[Plot]]s: a square of 500 m that a road runs into, of four meshes, and a round one with a bay at the water. */
object Yards {
  val bare: Land = Land(Lands.hills(high = 60, seed = 3), water = 28.5).withRoads(
    Road.asphalt(Array(Pga3dPoint(-900, 0, 60), Pga3dPoint(-300, 0, 20), Pga3dPoint(0, 0, 10), Pga3dPoint(250, 0, 10), Pga3dPoint(600, 0, 10))),
    Road.dirt(Array(Pga3dPoint(300, 0, -900), Pga3dPoint(320, 0, -300), Pga3dPoint(320, 0, 200))))

  private val square = Plot.rectangle(0, -200, 500, 300, step = 250.0 / 60)
  private val quarters = ArraySeq((0, 0), (1, 0), (0, 1), (1, 1)).map((i, k) => new Yard(bare, 60, (u, v) => (250 * (i + u), -200 + 250 * (k + v)), square))
  private val round = new Yard(bare, 60, (u, v) => {
    val (a, b) = (2 * u - 1, 2 * v - 1)
    val angle = Math.atan2(b, a)
    val radius = Math.max(Math.abs(a), Math.abs(b)) * 110 * (1 + 0.35 * Math.cos(3 * angle))
    (-200 + radius * Math.cos(angle), -120 + radius * Math.sin(angle))
  })
  val all: ArraySeq[Yard] = quarters :+ round
  val land: Land = bare.withPlots(square, round.plot)
}
