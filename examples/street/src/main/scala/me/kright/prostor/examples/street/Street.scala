package me.kright.prostor.examples.street

import me.kright.prostor.light.*
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.Placement
import me.kright.prostor.view.Environment

import java.nio.file.Path
import scala.collection.immutable.ArraySeq

/** What stands along a street, on both sides of it, and looks at the road.
 *
 * @param lawn where the ground of houses and trees is over the road, metres: that of `StreetModels.ground` */
final class Street(pieces: ArraySeq[StreetPiece], lawn: Double) {
  /** of [[Street.lantern]] */
  def lanterns: ArraySeq[Placement] = along(aside = 4.6, every = 30, scale = 0.17)((_, _) => true)

  /** Inside a bend there is no room for a house. */
  def roadside: Roadside = Roadside(
    houses = ArraySeq.tabulate(HouseKind.all.size)(kind => along(aside = 11.5, every = 15)((i, isInside) => i * 3 % 4 == kind && !isInside)),
    trees = along(aside = 8.2, every = 7.5)((_, _) => true))

  /** @param isThere is asked by the number in a piece and by whether it is inside a bend */
  private def along(aside: Double, every: Double, scale: Double = 1)(isThere: (Int, Boolean) => Boolean): ArraySeq[Placement] = {
    for (piece <- pieces; count = (piece.length / every).toInt; i <- 0 until count; side <- Seq(-1, 1) if isThere(i, side * piece.turn < 0)) yield {
      val margin = (piece.length - count * every) / 2
      piece.at(margin + every * (i + 0.5)) * Placement.at(side * aside, lawn, 0, yaw = side * Math.PI / 2, scale)
    }
  }
}


object Street {
  private val bulb = Lamp(Beam.around(way => 500 * (0.2 + 0.8 * CarBeams.smooth(0.4 - way.y))), LampColor.ofKelvin(2700))

  /** @param of loaded from [[lantern]] */
  def lamps(lights: Lighting, of: LoadedModel): PlacedLamp = lights.add(bulb, of.root, "LanternPole_Lantern")

  /** too dark to drive without lamps */
  def isDark(environment: Environment): Boolean = environment.lights.forall(_.illuminance.g < 300)

  val lantern: Path = Path.of(".tools/models/Lantern/Lantern.glb")
  /** metres from its zero to the edge of its foot, as it stands at a street */
  val lanternFoot = 0.36
}
