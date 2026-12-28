package me.kright.prostor.examples.town

import me.kright.gametools.mathutil.MathUtil
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.light.{Beam, Lamp, LampColor}
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.{LinearColor, Placement}

import scala.collection.immutable.ArraySeq

/** The lanterns, and the windows behind which somebody has light, by the hour and by how dark it is.
 *
 * @param onChurch, onFountain from where lamps look at them */
final class TownLights(app: ProstorApp, town: LoadedModel, lanterns: LoadedModel, wallLanterns: LoadedModel, shopLamps: LoadedModel, onChurch: ArraySeq[Placement], onFountain: ArraySeq[Placement]) {
  private val ofShops = app.lights.add(TownLights.shop, shopLamps.root, StreetThings.lamp)
  ofShops.castsShadow = false
  private val lamps = ArraySeq(lanterns, wallLanterns).map(of => app.lights.add(TownLights.lantern, of.root, StreetThings.lamp)) ++
    onChurch.map(app.lights.add(TownLights.flood, _)) ++ onFountain.map(app.lights.add(TownLights.underWater, _))
  private var shown = WindowLight(0, 0, 0)

  /** once a frame
   *
   * @param solarHour 0 to 24 */
  def show(solarHour: Double): Unit = {
    val lux = app.environment.lights.map(_.illuminance.g).maxOption.getOrElse(0.0)
    for (lamp <- lamps) lamp.factor = if (lux < 300) 1 else 0

    val now = TownLights.windows(solarHour, lux)
    ofShops.factor = if (now.shops > 0) 1 else 0
    val model = town.model
    if (model != null && now != shown) {
      app.scene.change(model.parameters("window", WindowMaterial.pane), now)
      app.scene.change(model.material("clock"), model.material("clock").value.copy(emission = if (now.lit > 0) LinearColor(12, 10, 6.5) else LinearColor.black))
      shown = now
    }
  }
}


object TownLights {
  private val lantern = Lamp(Beam.around(way => 150 * (0.25 + 0.75 * MathUtil.smoothStep(Math.clamp(0.5 - way.y, 0.0, 1.0)))), LampColor.ofKelvin(2600), reach = 24)

  private val shop = Lamp(Beam.cone(candela = 55, inner = 0.7, outer = 1.35), LampColor.ofKelvin(2800), reach = 6)
  private val flood = Lamp(Beam.cone(candela = 1900, inner = 0.35, outer = 0.75), LampColor.ofKelvin(3000), reach = 45)
  private val underWater = Lamp(Beam.cone(candela = 18, inner = 0.5, outer = 0.9), LampColor.ofKelvin(4200), reach = 9)

  /** Lights come on as it grows dark and go out as people go to bed: half of the rooms after sunset, one of twelve at two in the night.
   *
   * @param lux of the sun or the moon on what looks at it */
  def windows(solarHour: Double, lux: Double): WindowLight = {
    val dusk = MathUtil.smoothStep(Math.clamp((9 - Math.log(Math.max(lux, 1)) / Math.log(2)) / 3 + 0.4, 0.0, 1.0))
    val sinceNoon = (solarHour + 12) % 24
    val awake = 0.08 + 0.42 * (1 - MathUtil.smoothStep(Math.clamp((sinceNoon - 9.3) / 4.2, 0.0, 1.0))) + 0.35 * MathUtil.smoothStep(Math.clamp((sinceNoon - 17) / 2, 0.0, 1.0))
    WindowLight(lit = (dusk * Math.min(awake, 0.5)).toFloat, shops = (dusk * (if (sinceNoon < 12) 0.95 else 0.45)).toFloat, nits = 6)
  }
}
