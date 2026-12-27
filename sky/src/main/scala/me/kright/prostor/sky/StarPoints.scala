package me.kright.prostor.sky

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.Bisection
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.{Environment, GpuView, HdrPicture, ViewGlsl, ViewGroup, Viewpoint}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuUntypedAddress, IVec4, UInt}

import scala.collection.immutable.ArraySeq

/** The stars and the planets of a sky, each a point of light added to the picture: its lux over the solid angle of a pixel, less what the air takes. Clouds, the moon and all that is
 * drawn hide them. Only those that could be seen at the exposure of the picture are drawn: by day none.
 *
 * @param environment whose air they are seen through: `sky`, or what stands over it
 * @param sky         has the stars, and where they are */
final class StarPoints(compiler: ShaderCompiler, environment: Environment, sky: SkyEnvironment)(using VulkanDevice) extends AutoCloseable {
  /** How a star lies on the pixels. True: its light is shared among the four nearest by its place, all of it in one if it stands on its middle, so it goes smoothly from one to the
   * next. False: always one pixel, crisper, and it jumps. */
  var starsFlow: Boolean = true

  /** How much the stars twinkle, 0 for not at all, 1 as through the air of the Earth: more the lower they stand and the lower the eye is. Their light in the mean is the same. */
  var twinkle: Double = 1

  /** by which the stars twinkle, in seconds from any moment; it is as fine after days */
  var twinkleSeconds: Double = 0

  private val program = new VulkanProgram("sky/stars", ArraySeq(
    SkyGlsl.starsVertex(environment.glsl).compile(compiler, VulkanShaderStage.Vertex),
    ViewGlsl.pointLightFragment.compile(compiler, VulkanShaderStage.Fragment)))
  private var stars = StarPoints.none
  /** the brightest first; null without stars */
  private var buffer: VulkanBuffer[SkyStar] | Null = null
  /** lux of each in it */
  private var lux = Array.empty[Double]

  def draw(list: VulkanCommandList, viewpoint: Viewpoint, picture: HdrPicture): Unit = {
    draw(list, environment.write(list, viewpoint), viewpoint.origin, viewpoint.groups, picture)
  }

  /** After all that is opaque, before what is blended and before the resolve.
   *
   * @param written by `environment` in this list */
  def draw(list: VulkanCommandList, written: GpuUntypedAddress, origin: Pga3dPoint, groups: ArraySeq[ViewGroup], picture: HdrPicture): Unit = {
    // from afar all pixels look one way: a star would be there for a moment, spread over a pixel of a millionth of the angle
    if (!groups(0).cameras(0).far.isInfinite) return
    if (sky.stars ne stars) load(sky.stars)
    val planets = sky.heavens.planets
    val leastLux = StarPoints.leastShown / picture.exposure * StarPoints.solidAngle(groups)
    val starCount = countOver(leastLux)
    val hasPlanets = StarPoints.areAnyOver(planets, leastLux)
    if (starCount > 0 || hasPlanets) list.scope("stars") {
      val ofPlanets = if (hasPlanets) list.write(planets.size)(i => SkyStar(planets(i))) else GpuAddress[SkyStar](0)
      var i = 0
      while (i < groups.length) {
        val group = groups(i)
        val views = group.write(list, origin, picture)
        list.render(picture.kept, group.x, group.y, group.width, group.height) { render =>
          render.bind(program.pipeline(StarPoints.state, picture.kept))
          if (starCount > 0) {
            render.push(pushOf(group, views, buffer.nn.address, written, twinkle))
            render.draw(vertices = 6 * starCount)
          }
          if (hasPlanets) {
            render.push(pushOf(group, views, ofPlanets, written, twinkle * StarPoints.twinkleOfPlanets))
            render.draw(vertices = 6 * planets.size)
          }
        }
        i += 1
      }
    }
  }

  override def close(): Unit = {
    program.close()
    unload()
  }

  private def pushOf(group: ViewGroup, views: GpuAddress[GpuView], points: GpuAddress[SkyStar], written: GpuUntypedAddress, swing: Double): StarPointsPush = {
    StarPointsPush(sky.heavens.fromEquator, IVec4(group.x, group.y, group.width, group.height), sky.data.bend, views, points, written,
      flows = if (starsFlow) 1 else 0, twinkle = swing.toFloat, time = StarPoints.twinkleTime(twinkleSeconds))
  }

  private def load(shown: FlatArray[Star])(using device: VulkanDevice): Unit = {
    unload()
    stars = shown
    val sorted = shown.toArray.sortBy(-StarPoints.luxOf(_))
    lux = sorted.map(StarPoints.luxOf)
    if (sorted.nonEmpty) {
      val made = new VulkanBuffer[SkyStar]("sky/stars", sorted.length)
      buffer = made
      device.uploads.write(made.all)(i => SkyStar(sorted(i)))
    }
  }

  private def unload(): Unit = {
    val before = buffer
    if (before != null) before.close()
    buffer = null
  }

  private def countOver(least: Double): Int = Bisection.searchIndex(-1, lux.length)(lux(_) >= least) + 1
}


object StarPoints {
  val none: FlatArray[Star] = FlatArray.empty[Star]

  /** of the white of the screen: a fifth of the smallest step of 8 bits, for pixels aside of the axis are smaller */
  private inline val leastShown = 3e-5

  /** seconds after which all of the twinkling begins anew */
  private inline val twinklePeriod = 256.0

  /** of what a star has: a disc of 10″ to 40″ is seen through many places of the air at once */
  private inline val twinkleOfPlanets = 0.25

  /** 2³² are a [[twinklePeriod]] */
  private[sky] def twinkleTime(seconds: Double): UInt = {
    val periods = seconds / twinklePeriod
    UInt(((periods - Math.floor(periods)) * (1L << 32)).toLong.toInt)
  }

  private val state = VulkanPipelineState(cull = VulkanCull.None, depthWrite = false, blend = VulkanBlend.Add)

  private def luxOf(star: Star): Double = Math.max(star.light.r, Math.max(star.light.g, star.light.b))

  /** steradians of the finest pixel at the axis of its view */
  private def solidAngle(groups: ArraySeq[ViewGroup]): Double = {
    var angle = Double.PositiveInfinity
    var i = 0
    while (i < groups.length) {
      angle = Math.min(angle, groups(i).pixelAngle)
      i += 1
    }
    angle * angle
  }

  private def areAnyOver(planets: ArraySeq[Star], leastLux: Double): Boolean = {
    var i = 0
    while (i < planets.length && luxOf(planets(i)) < leastLux) i += 1
    i < planets.length
  }
}
