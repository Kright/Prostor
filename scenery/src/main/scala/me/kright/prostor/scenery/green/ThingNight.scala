package me.kright.prostor.scenery.green

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.scenery.{ScenerySky, ToldMaterials}
import me.kright.prostor.sky.EarthSky
import me.kright.prostor.view.Environment

import scala.annotation.tailrec

/** What glows of the things of streets, by how dark it is: lamps, windows of trams, lights of cars. */
final class ThingNight(app: ProstorApp) {
  private var own = ThingOwn(glow = 0, pixelAngle = 0)
  val materials: ToldMaterials[ThingOwn] = new ToldMaterials(app, ThingMaterial.materialType)(_ => own)
  private var dark = 0.0

  /** 1 at night, 0 by day */
  def share: Double = dark

  /** what the materials have been told of [[share]] */
  def glow: Float = own.glow

  /** Once a frame. By the sun of an [[EarthSky]], under whatever lies over it; under another sky by the clock alone.
   *
   * @return whether all that glows was told anew */
  def follow(hour: Double): Boolean = {
    val sky = ThingNight.earthUnder(app.environment)
    dark = if (sky != null) ScenerySky.nightBy(sky.heavens.sun.y) else if (hour > 20.5 || hour < 5) 1 else 0
    val angle = 0.8 / app.height
    val changes = Math.abs(share - own.glow) > 0.01 || (share == 0) != (own.glow == 0) || Math.abs(angle - own.pixelAngle) > 0.1 * angle
    if (changes) {
      own = ThingOwn(glow = share.toFloat, pixelAngle = angle.toFloat)
      materials.tellAgain()
    }
    changes
  }
}


private object ThingNight {
  @tailrec private def earthUnder(top: Environment): EarthSky | Null = top match {
    case sky: EarthSky => sky
    case _ =>
      val next = top.below
      if (next == null) null else earthUnder(next)
  }
}
