package me.kright.prostor.sky

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.gametools.util.closeOnFailure
import me.kright.prostor.view.{DirectionalLight, Environment, HdrPicture, OpenableEnvironment, ViewGroup, Viewpoint}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.GpuUntypedAddress
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanCommandList, VulkanDevice}

import scala.collection.immutable.ArraySeq

/** The sky over the Earth, all of this module in one: it may be made before there is a device, and a `ProstorApp` or an `EnvironmentStack` opens it. x is east, z is south. What is set holds from
 * the next frame on.
 *
 * @param heavensOrClock where the sun, the moon, the planets and the stars stand: `Heavens.over(latitude, dayOfYear, solarHour)`, or for a place and a moment
 *                `Almanac(latitude, longitude).at(moment)`, and the program sets [[heavens]] whenever the time goes. Or the time of the sky, which goes on by [[advance]] and which the user
 *                turns in the `SkyPanel` of `prostor-engine`
 * @param planet clear air or haze: `Planet.earth.hazy(visibility = 20_000)`
 * @param clouds made with null it never has any, and nothing of them is in the shaders; else others may be set at any time, `Clouds.none` too
 * @param detail what they cost
 * @param stars  by default none; those of the real sky are `BrightStars.load()` of `prostor-stars`. They and the planets are drawn, less what clouds hide
 * @param moonMap the face of the moon, `MoonFace.load()` there; by default an even disc */
final class EarthSky(heavensOrClock: Heavens | SkyClock, var planet: Planet = Planet.earth, var clouds: Clouds | Null = null, detail: CloudsDetail = CloudsDetail(),
                     var stars: FlatArray[Star] = StarPoints.none, var moonMap: MoonMap = MoonMap.even) extends OpenableEnvironment {
  private var source = heavensOrClock
  /** null where the program sets [[heavens]] itself */
  val clock: SkyClock | Null = heavensOrClock match {
    case clock: SkyClock => clock
    case _: Heavens => null
  }
  /** 1 for an eye that sees the face of the moon by night too, 0 for a white disc in a halo, as its cd/m² are: `SkyEnvironment.moonAdaptation` */
  var moonAdaptation: Double = SkyEnvironment.usualMoonAdaptation
  /** true: a star goes smoothly from pixel to pixel; false: it is always one, and jumps: `StarPoints.starsFlow` */
  var starsFlow: Boolean = true
  /** 0: the stars do not twinkle; 1: as in nature, for an eye at that height; more is more: `StarPoints.twinkle` */
  var twinkle: Double = 1
  private val hasClouds = clouds != null
  private var opened: OpenedEarthSky | Null = null
  private var white: Double = Double.PositiveInfinity
  private var twinkleSeconds = 0.0

  def heavens: Heavens = source match {
    case clock: SkyClock => clock.heavens
    case heavens: Heavens => heavens
  }

  /** with a clock they are the clock's, and nobody else sets them */
  def heavens_=(heavens: Heavens): Unit = {
    if (clock != null) throw new IllegalStateException("the heavens of this sky are those of its clock: set the hour, the day or the latitude of `clock`")
    source = heavens
  }

  /** The clock goes, the wind carries the clouds on and the stars twinkle, by seconds; called in each frame by who has them.
   *
   * @param ofStars those of the viewer, where the time of the world goes at another pace */
  def advance(seconds: Double, ofStars: Double): Unit = {
    twinkleSeconds += ofStars
    val clock = this.clock
    if (clock != null) clock.advance(seconds)
    val environment = opened
    if (environment != null && environment.cloudy != null) environment.cloudy.advance(seconds)
  }

  def advance(seconds: Double): Unit = advance(seconds, ofStars = seconds)

  override def open(compiler: ShaderCompiler, top: Environment)(using VulkanDevice): Unit = {
    if (opened != null) throw new IllegalStateException("this sky is of another program already: make one for each")
    val environment = new OpenedEarthSky(compiler, top, planet, if (hasClouds) detail else null)
    environment.closeOnFailure {
      if (hasStars) environment.stars
    }
    opened = environment
  }

  override val glsl: GlslPiece = if (hasClouds) CloudySky.glsl else SkyEnvironment.glsl

  /** of the last picture; before the first one, by what is set */
  override def lights: ArraySeq[DirectionalLight] = {
    val environment = opened
    if (environment == null || !environment.sky.isWritten) SkyEnvironment.lightsAt(planet, heavens) else environment.sky.lights
  }

  override def below: Environment | Null = null

  override def expose(white: Double): Unit = this.white = white

  override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress = {
    val environment = ofDevice
    val sky = environment.sky
    sky.planet = planet
    sky.heavens = heavens
    sky.stars = stars
    sky.moonMap = moonMap
    sky.moonAdaptation = moonAdaptation
    sky.expose(white)
    val over = environment.cloudy
    val now = clouds
    if (over != null) {
      over.clouds = if (now != null) now else Clouds.none
      return over.write(list, viewpoint)
    }

    if (now != null) throw new IllegalStateException("this sky was made without clouds, and its shaders have none: give it `Clouds.none` to begin with")
    sky.write(list, viewpoint)
  }

  override def drawFar(list: VulkanCommandList, written: GpuUntypedAddress, origin: Pga3dPoint, groups: ArraySeq[ViewGroup], picture: HdrPicture): Unit = {
    if (hasStars) {
      val points = ofDevice.stars
      points.starsFlow = starsFlow
      points.twinkle = twinkle
      points.twinkleSeconds = twinkleSeconds
      points.draw(list, written, origin, groups, picture)
    }
  }

  private def hasStars: Boolean = stars.size > 0 || heavens.planets.nonEmpty

  override def close(): Unit = {
    val environment = opened
    opened = null
    if (environment != null) environment.close()
  }

  private def ofDevice: OpenedEarthSky = {
    val environment = opened
    if (environment == null) throw new IllegalStateException("this sky has no device yet: give it to a ProstorApp as its `environment`, or to an EnvironmentStack; one that stands over it names it as its `below`")
    environment
  }
}
