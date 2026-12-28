package me.kright.prostor.acoustics

import me.kright.prostor.model.{Material, MaterialState}

/** What a wall does to sound. All are shares from 0 to 1.
 *
 * @param absorption   of the power that meets it: 0 is a mirror
 * @param scattering   of what is thrown back, how much goes everywhere and not as from a mirror
 * @param transmission of the pressure, so 0.1 is 20 dB less behind it; a shadow is never deeper than what goes round a wall, 15, 21 and 24 dB */
final case class AcousticMaterial(absorption: AcousticBands, scattering: Double, transmission: AcousticBands) derives CanEqual {
  require(absorption.isWithin(0, 1) && transmission.isWithin(0, 1) && scattering >= 0 && scattering <= 1, s"shares from 0 to 1, not $this")
}


/** Numbers of tables for architects, rounded, as walls of a street have them. */
object AcousticMaterial {
  val concrete: AcousticMaterial = solid(0.02, 0.03, 0.05, scattering = 0.05)
  val brick: AcousticMaterial = solid(0.03, 0.04, 0.07, scattering = 0.1)
  val rock: AcousticMaterial = solid(0.03, 0.05, 0.08, scattering = 0.3)
  val asphalt: AcousticMaterial = solid(0.02, 0.03, 0.05, scattering = 0.05)
  val gravel: AcousticMaterial = solid(0.4, 0.7, 0.8, scattering = 0.3)
  val soil: AcousticMaterial = solid(0.3, 0.55, 0.6, scattering = 0.4)
  val grass: AcousticMaterial = solid(0.3, 0.75, 0.95, scattering = 0.6)
  val snow: AcousticMaterial = solid(0.5, 0.85, 0.95, scattering = 0.4)
  val water: AcousticMaterial = solid(0.01, 0.01, 0.02, scattering = 0.1)
  val plaster: AcousticMaterial = AcousticMaterial(AcousticBands(0.12, 0.06, 0.05), 0.05, AcousticBands(0.06, 0.05, 0.005))
  val glass: AcousticMaterial = AcousticMaterial(AcousticBands(0.1, 0.04, 0.02), 0.05, AcousticBands(0.06, 0.04, 0.01))
  val wood: AcousticMaterial = AcousticMaterial(AcousticBands(0.15, 0.1, 0.07), 0.1, AcousticBands(0.07, 0.014, 0.005))
  /** a sheet, as of a body of a car */
  val steel: AcousticMaterial = AcousticMaterial(AcousticBands(0.1, 0.06, 0.05), 0.05, AcousticBands(0.2, 0.025, 0.01))
  /** a hedge, the crown of a tree: what goes in seldom comes out again */
  val foliage: AcousticMaterial = AcousticMaterial(AcousticBands(0.85, 0.85, 0.9), 0.9, AcousticBands(0.8, 0.7, 0.4))
  /** of bars or wire: a mesh has it as a whole sheet, and what does not meet a bar goes through or is lost, but is not thrown back */
  val fence: AcousticMaterial = AcousticMaterial(AcousticBands(0.95, 0.95, 0.95), 0.5, AcousticBands(0.95, 0.95, 0.95))

  /** in this order: "grassy rock" is rock, and a "wooden fence" is wood */
  private val byName = Vector("asphalt" -> asphalt, "tarmac" -> asphalt, "gravel" -> gravel, "concrete" -> concrete, "brick" -> brick, "rock" -> rock, "stone" -> rock, "snow" -> snow,
    "water" -> water, "wood" -> wood, "plank" -> wood, "glass" -> glass, "fence" -> fence, "railing" -> fence, "steel" -> steel, "metal" -> steel, "foliage" -> foliage, "leaves" -> foliage, "grass" -> grass, "soil" -> soil, "dirt" -> soil)

  /** By a word in its name; else by its looks: what light goes through is glass, metal is steel, leaves and what has holes are foliage, and all else is plaster. */
  def of(material: Material): AcousticMaterial = {
    val name = material.name.toLowerCase.nn
    byName.collectFirst { case (word, known) if name.contains(word) => known }.getOrElse {
      if (material.transmission > 0) glass
      else if (material.metallic >= 0.5) steel
      else if (material.state.isInstanceOf[MaterialState.CutOut] || material.diffuseTransmission > 0) foliage
      else plaster
    }
  }

  private def solid(low: Double, middle: Double, high: Double, scattering: Double): AcousticMaterial =
    AcousticMaterial(AcousticBands(low, middle, high), scattering, AcousticBands(0.015, 0.002, 0.001))
}
