package me.kright.prostor.scene

import me.kright.prostor.view.LineColor
import me.kright.prostor.scene.ViewStop.*

import scala.collection.immutable.ArraySeq

/** What of a scene is painted in place of its light, by a [[SceneViews]].
 *
 * @param title for a legend
 * @param stops the colours of its numbers, straight between two neighbours; none if what it tells is a colour already, or a sum of light
 * @param isSum whether all that lies in a sample is added up, else the nearest is told of */
enum SceneView(val title: String, val stops: ArraySeq[ViewStop], val isSum: Boolean = false) derives CanEqual {
  /** as the pixels of that number have it
   *
   * @param at see [[ViewStop.at]] */
  def colorOf(at: Double): LineColor = {
    val next = stops.indexWhere(_.at > at)
    if (next == 0) stops.head.color
    else if (next < 0) stops.last.color
    else {
      val (a, b) = (stops(next - 1), stops(next))
      val share = (at - a.at) / (b.at - a.at)
      LineColor(a.red + share * (b.red - a.red), a.green + share * (b.green - a.green), a.blue + share * (b.blue - a.blue))
    }
  }

  /** how many times the light of a sample is worked out: once for what is solid, once more for each marking and glass over it */
  case Overdraw extends SceneView("light of a sample worked out, times", timesOver, isSum = true)
  /** how many surfaces lie in a sample, as if none hid another */
  case Layers extends SceneView("surfaces one behind another", timesOver, isSum = true)
  /** needs `VulkanFeature.Barycentrics` */
  case Triangles extends SceneView("pixels of a triangle", scale(red -> 1, yellow -> 4, green -> 16, blue -> 64)(Math.log(_) / Math.log(2)))
  /** By its number in the mesh, between two in the middle of a switch. That of a node which is itself a version, by the `childrenAreVersions` of a [[NodeLod]], is added. */
  case Versions extends SceneView("version of the mesh", scale(blue -> 0, cyan -> 1, green -> 2, yellow -> 3, red -> 4)(identity))
  /** x, y and z of the world as red, green and blue, 0.5 is 0; after the map of the material */
  case Normals extends SceneView("normal: x red, y green, z blue", ArraySeq.empty)
  /** the finest level is 0 */
  case SunMaps extends SceneView("level of the sun's shadow, magenta: a precise box, grey: none", scale(blue -> 0, cyan -> 1, green -> 2, yellow -> 4, red -> 6)(identity))
  /** how many are gone through for a pixel */
  case Lamps extends SceneView("lamps gone through, however weak", scale(dark -> 0, blue -> 1, green -> 4, yellow -> 12, red -> 32)(identity))
  /** of the map of the colour; grey has none */
  case Texels extends SceneView("texels a metre, grey: no map", scale(blue -> 64, green -> 256, yellow -> 1024, red -> 4096)(Math.log(_) / Math.log(2)))
  /** How many are traced for a sample, by all that lies in it: `RaySettings.perPixel`, and one more for each further turn of a ray.
   * This and [[RayLight]] need a scene whose `reflections` send some. */
  case Rays extends SceneView("rays traced", timesOver, isSum = true)
  /** what they bring to the eye, by the exposure of the picture and before the air */
  case RayLight extends SceneView("light that rays bring", ArraySeq.empty, isSum = true)
}


object SceneView {
  /** where there may be none */
  given CanEqual[SceneView | Null, SceneView | Null] = CanEqual.derived
}
