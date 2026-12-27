package me.kright.prostor.view

import me.kright.gametools.pga3d.Pga3dVector

/** Of a uniform sky.
 *
 * @param lost    what facets that reflect all do not send back at once
 * @param grazing what comes back from facets that reflect (1 - cosine)^5 alone */
final case class FacetShares(lost: Double, grazing: Double)

/** The BRDF of `brdf.glsl` in doubles, with integrals where the shader has fits. The normal is (0, 0, 1), `alpha` is the square of roughness. */
object ReferenceBrdf {
  def ggx(alpha: Double, cosine: Double): Double = {
    val spread = 1 - cosine * cosine * (1 - alpha * alpha)
    alpha * alpha / (Math.PI * spread * spread)
  }

  def visibility(alpha: Double, eyeCosine: Double, lightCosine: Double): Double = {
    1 / (4 * eyeCosine * lightCosine * (1 + shadowing(alpha, eyeCosine) + shadowing(alpha, lightCosine)))
  }

  /** directions to the light for a mirror of visible facets, `side`² of them */
  def mirrored(alpha: Double, toEye: Pga3dVector, side: Int): Seq[Pga3dVector] = {
    for (i <- 0 until side; k <- 0 until side) yield {
      val facet = visibleFacet(alpha, toEye, (i + 0.5) / side, (k + 0.5) / side)
      facet * (2 * facet.antiDotI(toEye)) - toEye
    }
  }

  /** how dense [[mirrored]] is at `toLight` */
  def mirroredDensity(alpha: Double, toEye: Pga3dVector, toLight: Pga3dVector): Double = {
    ggx(alpha, (toEye + toLight).normalizedByNorm.z) / (1 + shadowing(alpha, toEye.z)) / (4 * toEye.z)
  }

  def shares(alpha: Double, eyeCosine: Double, side: Int = 100): FacetShares = {
    val toEye = leaning(eyeCosine)
    var returned = 0.0
    var ofGrazing = 0.0
    for (toLight <- mirrored(alpha, toEye, side) if toLight.z > 0) {
      val seen = (1 + shadowing(alpha, eyeCosine)) / (1 + shadowing(alpha, eyeCosine) + shadowing(alpha, toLight.z))
      returned += seen
      ofGrazing += seen * Math.pow(1 - (toEye + toLight).normalizedByNorm.antiDotI(toEye), 5)
    }
    FacetShares(1 - returned / (side * side), ofGrazing / (side * side))
  }

  /** over all directions of the eye, each by its cosine */
  def meanShares(ofCosine: Double => FacetShares, steps: Int = 80): FacetShares = {
    val all = for (i <- 0 until steps) yield {
      val root = (i + 0.5) / steps
      val weight = 4 * root * root * root / steps
      val shares = ofCosine(root * root)
      (shares.lost * weight, shares.grazing * weight)
    }
    FacetShares(all.map(_._1).sum, all.map(_._2).sum)
  }

  /** What a light of one lux becomes in one channel: metals and dielectrics side by side. */
  def reflectedLight(color: Double, metallic: Double, alpha: Double, toEye: Pga3dVector, toLight: Pga3dVector,
                     ofEye: FacetShares, ofLight: FacetShares, means: FacetShares, diffuseRoughness: Double = 0, specular: Double = 1): Double = {
    def facets(f0: Double): Double = {
      val halfway = (toEye + toLight).normalizedByNorm
      val fresnel = f0 + (1 - f0) * Math.pow(1 - halfway.antiDotI(toEye), 5)
      fresnel * ggx(alpha, halfway.z) * visibility(alpha, toEye.z, toLight.z) + bounced(f0, means) * ofEye.lost * ofLight.lost / (Math.PI * means.lost)
    }

    val base = color * RoughBase(diffuseRoughness).reflected(toEye, toLight)
    val dielectric = specular * facets(0.04) +
      base * throughFacets(ofEye, means, specular) * throughFacets(ofLight, means, specular) / throughFacets(means, means, specular)
    toLight.z * ((1 - metallic) * dielectric + metallic * facets(color))
  }

  /** What a light of one lux on the other side becomes in one channel.
   *
   * @param color of what goes through, its share in it */
  def lightThrough(color: Double, toEye: Pga3dVector, toLight: Pga3dVector, ofEye: FacetShares, ofLight: FacetShares, means: FacetShares, specular: Double = 1): Double =
    -toLight.z * color / Math.PI * throughFacets(ofEye, means, specular) * throughFacets(ofLight, means, specular) / throughFacets(means, means, specular)

  /** What the sky becomes in one channel, cd/m².
   *
   * @param mirrored    what a mirror of this roughness shows, cd/m²
   * @param illuminance lux */
  def reflectedSky(color: Double, metallic: Double, ofEye: FacetShares, means: FacetShares, mirrored: Double, illuminance: Double,
                   specular: Double = 1): Double = {
    def facets(f0: Double): Double = {
      (f0 * (1 - ofEye.lost) + (1 - f0) * ofEye.grazing) * mirrored + bounced(f0, means) * ofEye.lost * illuminance / Math.PI
    }

    val dielectric = specular * facets(0.04) + color * throughFacets(ofEye, means, specular) * illuminance / Math.PI
    (1 - metallic) * dielectric + metallic * facets(color)
  }

  /** the share of light that goes through the facets of a dielectric */
  def throughFacets(shares: FacetShares, means: FacetShares, specular: Double = 1): Double = {
    1 - specular * (0.04 * (1 - shares.lost) + 0.96 * shares.grazing + bounced(0.04, means) * shares.lost)
  }

  private def bounced(f0: Double, means: FacetShares): Double = {
    val mean = f0 + (1 - f0) / 21
    mean * mean * (1 - means.lost) / (1 - mean * means.lost)
  }

  /** a unit vector with this cosine to the normal */
  def leaning(cosine: Double, turn: Double = 0): Pga3dVector = {
    val sine = Math.sqrt(1 - cosine * cosine)
    Pga3dVector(sine * Math.cos(turn), sine * Math.sin(turn), cosine)
  }

  /** the lambda of Smith */
  private def shadowing(alpha: Double, cosine: Double): Double = {
    (Math.sqrt(1 + alpha * alpha * (1 / (cosine * cosine) - 1)) - 1) / 2
  }

  /** Heitz 2018, "Sampling the GGX Distribution of Visible Normals"; `u` and `v` from 0 to 1 */
  private def visibleFacet(alpha: Double, toEye: Pga3dVector, u: Double, v: Double): Pga3dVector = {
    val stretched = Pga3dVector(alpha * toEye.x, alpha * toEye.y, toEye.z).normalizedByNorm
    val flat = Math.hypot(stretched.x, stretched.y)
    val along = if (flat > 0) Pga3dVector(-stretched.y / flat, stretched.x / flat, 0) else Pga3dVector(1, 0, 0)
    val across = Pga3dVector.crossRightHanded(stretched, along)
    val x = Math.sqrt(u) * Math.cos(2 * Math.PI * v)
    val part = (1 + stretched.z) / 2
    val y = (1 - part) * Math.sqrt(1 - x * x) + part * Math.sqrt(u) * Math.sin(2 * Math.PI * v)
    val facet = along * x + across * y + stretched * Math.sqrt(Math.max(0, 1 - x * x - y * y))
    Pga3dVector(alpha * facet.x, alpha * facet.y, Math.max(0, facet.z)).normalizedByNorm
  }
}
