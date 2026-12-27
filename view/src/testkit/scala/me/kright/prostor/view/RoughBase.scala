package me.kright.prostor.view

import me.kright.gametools.pga3d.Pga3dVector

/** A white base of EON: Portsmouth, Kutz, Hill 2025, "EON: A Practical Energy-Preserving Rough Diffuse BRDF", with its integral, not its fit. The normal is (0, 0, 1). */
final case class RoughBase(roughness: Double) {
  private val alone = 1 / (1 + (0.5 - 2 / (3 * Math.PI)) * roughness)
  private val lostInMean = 1 - alone * (1 + (2.0 / 3 - 28 / (15 * Math.PI)) * roughness)

  /** cd/m² for a lux across the light and a cosine of 1 */
  def reflected(toEye: Pga3dVector, toLight: Pga3dVector): Double = {
    val side = toEye.antiDotI(toLight) - toEye.z * toLight.z
    val once = alone * (1 + roughness * (if (side > 0) side / Math.max(toEye.z, toLight.z) else side))
    val several = if (roughness == 0) 0 else lost(toEye.z) * lost(toLight.z) / lostInMean
    (once + several) / Math.PI
  }

  /** of a uniform sky, what does not come back from the first grain */
  private def lost(cosine: Double): Double = {
    val sine = Math.sqrt(1 - cosine * cosine)
    val returned = sine * (Math.acos(cosine) - sine * cosine) + 2.0 / 3 * (sine / cosine * (1 - sine * sine * sine) - sine)
    1 - alone * (1 + roughness / Math.PI * returned)
  }
}
