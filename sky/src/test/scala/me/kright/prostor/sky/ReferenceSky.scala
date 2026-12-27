package me.kright.prostor.sky

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.Radiance

/** The light of the sun scattered once, in doubles and small steps, over a black ground. */
final class ReferenceSky(planet: Planet, height: Double, sun: Pga3dVector) {
  private val eye = Pga3dVector(0, planet.radius + height, 0)

  def radiance(direction: Pga3dVector): Pga3dVector = {
    val steps = 1500
    val end = endOf(direction)
    val cosine = direction antiDotI sun
    var light = Pga3dVector.zero
    var depth = PerChannel.zero
    for (i <- 0 until steps) {
      // the shortest steps are at the eye
      val from = end * Math.pow(i.toDouble / steps, 2)
      val to = end * Math.pow((i + 1.0) / steps, 2)
      val place = eye + direction * ((from + to) / 2)
      val over = place.norm - planet.radius
      var extinction = planet.ozone.absorption * Math.max(0.0, 1 - Math.abs(over - planet.ozone.middle) / planet.ozone.halfWidth)
      var scattered = PerChannel.zero
      for (layer <- Array(planet.molecules, planet.haze)) {
        val density = Math.exp(-over / layer.scaleHeight)
        extinction += layer.extinction * density
        scattered += layer.scattering * (density * phase(layer.forward, cosine))
      }
      val column = new AirColumn(planet, over, (place antiDotI sun) / place.norm)
      val lit = column.transmittance * column.shareAbove(planet.sunRadius)
      val middle = depth + extinction * ((to - from) / 2)
      light = light + Pga3dVector(
        planet.sunlight.r * lit.r * scattered.r * Math.exp(-middle.r),
        planet.sunlight.g * lit.g * scattered.g * Math.exp(-middle.g),
        planet.sunlight.b * lit.b * scattered.b * Math.exp(-middle.b)) * (to - from)
      depth += extinction * (to - from)
    }
    light
  }

  private def endOf(direction: Pga3dVector): Double = {
    val along = eye.y * direction.y
    val ground = along * along - (eye.y * eye.y - planet.radius * planet.radius)
    if (along < 0 && ground > 0) -along - Math.sqrt(ground)
    else -along + Math.sqrt(along * along + Math.pow(planet.radius + planet.airHeight, 2) - eye.y * eye.y)
  }

  private def phase(g: Double, cosine: Double): Double = {
    3 / (8 * Math.PI) * (1 - g * g) * (1 + cosine * cosine) / ((2 + g * g) * Math.pow(1 + g * g - 2 * g * cosine, 1.5))
  }
}


object ReferenceSky {
  /** a planet whose air is so thin that nothing is scattered twice, over a black ground, with no light of the night */
  def thin(planet: Planet, share: Double): Planet = {
    def of(layer: AirLayer): AirLayer = layer.copy(scattering = layer.scattering * share, absorption = layer.absorption * share)

    planet.copy(refractivity = 0, molecules = of(planet.molecules), haze = of(planet.haze), ozone = planet.ozone.copy(absorption = planet.ozone.absorption * share),
      ground = PerChannel.zero, nightLight = Radiance(0, 0, 0))
  }
}
