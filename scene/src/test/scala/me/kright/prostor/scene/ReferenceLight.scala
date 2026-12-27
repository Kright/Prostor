package me.kright.prostor.scene

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.view.{DirectionalLight, FacetShares, PlainEnvironment, Radiance, ReferenceBrdf}
import me.kright.prostor.model.LinearColor

import scala.collection.mutable

/** What the pipelines of materials make of a surface under a plain sky, by the integrals of [[ReferenceBrdf]]. */
final class ReferenceLight(environment: PlainEnvironment) {
  private val means = mutable.HashMap[Double, FacetShares]()

  /** cd/m² of the surface over `behind`
   *
   * @param turned how much the normal of the mesh turns from a pixel to its neighbours: the sum of two squares */
  def seen(surface: SeenSurface, toEye: Pga3dVector, turned: Double, behind: Radiance = Radiance(0, 0, 0)): Radiance = {
    val roughness = Math.pow(Math.min(Math.pow(surface.roughness, 4) + Math.min(turned / Math.PI, 0.18), 1), 0.25)
    val alpha = roughness * roughness
    val ofMeans = means.getOrElseUpdate(alpha, ReferenceBrdf.meanShares(ReferenceBrdf.shares(alpha, _, side = 40)))
    val eye = aside(surface.normal, toEye)
    val ofEye = ReferenceBrdf.shares(alpha, eye.z, side = 50)
    val height = surface.normal.y * 2 * eye.z - toEye.y

    require(surface.transmission == 0 && surface.diffuseTransmission == 0 || surface.metallic == 0)

    // the colour of a dielectric is under its facets, black has the facets alone
    def withoutBase(share: Double => Double, color: Double): Double = {
      share(0) * surface.transmission + share(color) * (1 - surface.transmission)
    }

    def ofLight(light: DirectionalLight, color: Double): Double = {
      val toLight = aside(surface.normal, light.towards)
      if (toLight.z <= 0) 0
      else ReferenceBrdf.reflectedLight(color, surface.metallic, alpha, eye, toLight, ofEye, ReferenceBrdf.shares(alpha, toLight.z, side = 50), ofMeans,
        surface.diffuseRoughness, surface.specular)
    }

    // through: the colour of what goes through, its share in it
    def fromBehind(light: DirectionalLight, through: Double): Double = {
      val toLight = aside(surface.normal, light.towards)
      if (toLight.z >= 0 || through == 0) 0
      else ReferenceBrdf.lightThrough(through, eye, toLight, ofEye, ReferenceBrdf.shares(alpha, -toLight.z, side = 50), ofMeans, surface.specular)
    }

    def channel(of: Radiance => Double, lux: DirectionalLight => Double, ofColor: LinearColor => Double): Double = {
      val color = ofColor(surface.color) * (1 - surface.diffuseTransmission)
      val through = ofColor(surface.color) * surface.diffuseTransmission * ofColor(surface.diffuseTransmissionColor)
      val mirrored = sky(of, height * (1 - alpha * (0.593 - 0.26 * alpha)))
      val illuminance = Math.PI * sky(of, surface.normal.y * 2 / 3)
      val bySky = withoutBase(ReferenceBrdf.reflectedSky(_, surface.metallic, ofEye, ofMeans, mirrored, illuminance, surface.specular), color) +
        through * ReferenceBrdf.throughFacets(ofEye, ofMeans, surface.specular) * sky(of, -surface.normal.y * 2 / 3)
      val byLights = environment.lights.map(light => lux(light) * (withoutBase(ofLight(light, _), color) + fromBehind(light, through))).sum
      surface.opacity * (bySky * surface.occlusion + byLights + ofColor(surface.emission)) + shareBehind(surface, ofEye, ofMeans) * of(behind)
    }

    Radiance(channel(_.r, _.illuminance.r, _.r), channel(_.g, _.illuminance.g, _.g), channel(_.b, _.illuminance.b, _.b))
  }

  def background(direction: Pga3dVector): Radiance = Radiance(sky(_.r, direction.y), sky(_.g, direction.y), sky(_.b, direction.y))

  private def shareBehind(surface: SeenSurface, ofEye: FacetShares, means: FacetShares): Double = {
    val mean = (surface.color.r + surface.color.g + surface.color.b) / 3
    1 - surface.opacity * (1 - surface.transmission * mean * ReferenceBrdf.throughFacets(ofEye, means, surface.specular))
  }

  private def sky(of: Radiance => Double, height: Double): Double = {
    of(environment.ground) + (of(environment.sky) - of(environment.ground)) * (0.5 + 0.5 * height)
  }

  /** `v` where `normal` is (0, 0, 1) */
  private def aside(normal: Pga3dVector, v: Pga3dVector): Pga3dVector = {
    val x = Pga3dVector.crossRightHanded(normal, if (Math.abs(normal.x) < 0.7) Pga3dVector.x else Pga3dVector.y).normalizedByNorm
    Pga3dVector(x.antiDotI(v), Pga3dVector.crossRightHanded(normal, x).antiDotI(v), normal.antiDotI(v))
  }
}
