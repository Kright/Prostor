package me.kright.prostor.examples.street

import me.kright.prostor.light.Lighting
import me.kright.prostor.loading.LoadedModel

import scala.collection.immutable.ArraySeq

/** The lamps of a [[CarModel]]: dipped headlamps that keep to the right, and at the back those that are bright when it brakes. */
final class CarLamps(lights: Lighting, car: LoadedModel) {
  private val ahead = ArraySeq("lamp_left", "lamp_right").map(lights.add(CarBeams.low, car.root, _, shinesThrough = car.root))
  private val behind = ArraySeq("brake_left", "brake_right").map(lights.add(CarBeams.brake, car.root, _, shinesThrough = car.root))

  def show(isDark: Boolean, isBraking: Boolean): Unit = {
    for (lamp <- ahead) lamp.factor = if (isDark) 1 else 0
    for (lamp <- behind) lamp.factor = if (isBraking) 1 else if (isDark) 0.1 else 0
  }
}
