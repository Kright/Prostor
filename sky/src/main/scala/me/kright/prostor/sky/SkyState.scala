package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.{DirectionalLight, Illuminance}

import scala.collection.immutable.ArraySeq

/** all that a sky seen from one height depends on: where the sun and the moon stand */
private[sky] final case class SkyState(planet: Planet, sun: Pga3dVector, moon: Pga3dVector | Null, originHeight: Double) derives CanEqual {
  import SkyState.{areClose, given}

  def isOf(planet: Planet, sun: Pga3dVector, moon: Pga3dVector | Null, originHeight: Double): Boolean = {
    this.originHeight == originHeight && this.sun == sun && this.moon == moon && this.planet == planet
  }

  /** whether [[forTables]] of both is the same */
  def isLike(planet: Planet, sun: Pga3dVector, moon: Pga3dVector | Null, originHeight: Double): Boolean = {
    this.originHeight == originHeight && areClose(this.sun, sun) && areClose(this.moon, moon) && this.planet == planet
  }

  /** The tables are computed for a sun and a moon on a grid of 0.0035 of a degree, so in real time they last for a second; where the light of dusk is another at each step, of a
   * quarter of that. What they hold does not depend on what was shown before. */
  def forTables: SkyState = {
    val shining = moon
    copy(sun = SkyState.onGrid(sun), moon = if (shining == null) null else SkyState.onGrid(shining))
  }

  def bend: AirBend = AirBend(planet, SkyEye.heightOver(planet, originHeight))

  /** with the sun and the moon where they are seen */
  def bent: SkyState = {
    val bend = this.bend
    val shining = moon
    copy(sun = bend.seen(sun), moon = if (shining == null) null else bend.seen(shining))
  }

  def moonNits: MoonNits = {
    if (moon == null) MoonNits.none
    else {
      val body = SkyBody.of(bent).elements(1)
      val left = new AirColumn(planet, SkyEye.heightOver(planet, originHeight), Math.max(body.towards.y, 0)).transmittance.g
      // of a full one the shade of Lommel and Seeliger is a half
      MoonNits(lit = 0.5 * body.disc.g * left, dark = body.dark.g * left)
    }
  }

  /** see [[SkyEnvironment.lights]] */
  def lights: ArraySeq[DirectionalLight] = {
    val height = SkyEye.heightOver(planet, originHeight)
    val bend = this.bend
    val bodies = SkyBody.of(bent)
    val all = ArraySeq.tabulate(if (moon == null) 1 else 2) { i =>
      val body = bodies.elements(i)
      val column = new AirColumn(planet, height, body.towards.y)
      val left = column.transmittance * (column.shareAbove(body.radius) * bend.flatness(Math.asin(Math.clamp(body.towards.y, -1.0, 1.0))))
      DirectionalLight(body.towards, Illuminance(body.illuminance.r * left.r, body.illuminance.g * left.g, body.illuminance.b * left.b))
    }.sortBy(-_.illuminance.luminance)
    all.filter(light => (light eq all.head) || light.illuminance.luminance > all.head.illuminance.luminance * 1e-4)
  }
}


private[sky] object SkyState {
  private given CanEqual[Pga3dVector | Null, Pga3dVector | Null] = CanEqual.derived

  private def onGrid(sine: Double, cells: Double): Double = Math.rint(sine * cells) / cells

  private def onGrid(towards: Pga3dVector): Pga3dVector = {
    val cells = cellsFor(towards)
    Pga3dVector(onGrid(towards.x, cells), onGrid(towards.y, cells), onGrid(towards.z, cells)).normalizedByNorm
  }

  /** from 19 degrees under the horizon to 6 over it the light goes down by up to 1.2 steps of 8 bits in 0.0035 of a degree */
  private def cellsFor(towards: Pga3dVector): Double = if (towards.y > -0.32 && towards.y < 0.1) 65536 else 16384

  private def areClose(a: Pga3dVector | Null, b: Pga3dVector | Null): Boolean = {
    if (a == null || b == null) a == b
    else {
      val cells = cellsFor(a)
      cells == cellsFor(b) && onGrid(a.x, cells) == onGrid(b.x, cells) && onGrid(a.y, cells) == onGrid(b.y, cells) && onGrid(a.z, cells) == onGrid(b.z, cells)
    }
  }
}
