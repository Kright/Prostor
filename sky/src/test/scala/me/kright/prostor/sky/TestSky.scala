package me.kright.prostor.sky

import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{Camera, EnvironmentAsker, Illuminance, SkyQuestion, ViewGroup, Viewpoint}
import me.kright.prostor.sky.TestSky.{luminance, up}
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanDevice}

import scala.collection.immutable.ArraySeq

/** A sky whose functions are asked by the CPU.
 *
 * @param clouds none of their shaders if it is null */
final class TestSky(compiler: ShaderCompiler, clouds: Clouds | Null = null, detail: CloudsDetail = TestSky.detail)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val sky: SkyEnvironment = scope(new SkyEnvironment(compiler))
  private val overcast: CloudySky | Null = if (clouds == null) null else scope(new CloudySky(sky, compiler, detail))
  if (clouds != null) cloudy.clouds = clouds
  private lazy val radiances = asker(EnvironmentAsker.radiance)
  private lazy val behinds = asker(EnvironmentAsker.behind)
  private lazy val illuminances = asker(EnvironmentAsker.illuminance)
  private lazy val airs = asker(EnvironmentAsker.air)
  private lazy val lefts = asker(EnvironmentAsker.left)
  private lazy val throughs = asker(EnvironmentAsker.through)

  /** of a sky that was made with clouds */
  def cloudy: CloudySky = overcast.nn

  /** other clouds, without those before them going over into them */
  def show(clouds: Clouds): Unit = {
    cloudy.clouds = clouds
    cloudy.forgetViews()
  }

  /** what is left of the first of the lights */
  def through(places: ArraySeq[Pga3dPoint]): ArraySeq[Double] = {
    throughs.ask(places.map(place => SkyQuestion(up, place = place - Pga3dPoint(0, 0, 0)))).map(_.x)
  }

  /** the same for an eye at a height, the places on the ground */
  def throughFrom(places: ArraySeq[Pga3dPoint], height: Double): ArraySeq[Double] = {
    throughs.ask(places.map(place => SkyQuestion(up, place = place - Pga3dPoint(0, height, 0))), Pga3dPoint(0, height, 0)).map(_.x)
  }

  /** on level ground, of sun and sky, in the mean over a tile of the clouds */
  def whole(height: Double = 0): Pga3dVector = {
    val ofSky = illuminance(ArraySeq(up), height).head
    val places = ArraySeq.tabulate(1024)(i => Pga3dPoint((i % 32) * 750.0, height, (i / 32) * 750.0))
    val open = if (overcast == null) 1.0 else through(places).sum / places.size
    ofSky + TestSky.vector(sky.lights(0).illuminance) * (Math.max(sky.lights(0).towards.y, 0) * open)
  }

  /** cd/m² without the discs of the sun and the moon, unless `withDiscs` */
  def radiance(directions: ArraySeq[Pga3dVector], height: Double = 0, roughness: Double = 0, withDiscs: Boolean = false): ArraySeq[Pga3dVector] = {
    if (withDiscs) radiances.askFrom(ArraySeq(TestSky.telescope(Pga3dPoint(0, height, 0))), directions.map(SkyQuestion(_))).head
    else radiances.ask(directions.map(SkyQuestion(_, if (roughness > 0) roughness.toFloat else TestSky.withoutDiscs)), Pga3dPoint(0, height, 0))
  }

  /** without the discs */
  def radianceFrom(directions: ArraySeq[Pga3dVector], eye: Pga3dPoint): ArraySeq[Pga3dVector] = radiances.ask(directions.map(SkyQuestion(_, TestSky.withoutDiscs)), eye)

  /** the same for several viewpoints in one list */
  def radianceOf(viewpoints: ArraySeq[Viewpoint], directions: ArraySeq[Pga3dVector]): ArraySeq[ArraySeq[Pga3dVector]] =
    radiances.askFrom(viewpoints, directions.map(SkyQuestion(_, TestSky.withoutDiscs)))

  /** what is behind all things for viewpoints of one list, with the discs */
  def behind(viewpoints: ArraySeq[Viewpoint], directions: ArraySeq[Pga3dVector]): ArraySeq[ArraySeq[Pga3dVector]] = behinds.askFrom(viewpoints, directions.map(SkyQuestion(_)))

  def behind(eye: Pga3dPoint, directions: ArraySeq[Pga3dVector]): ArraySeq[Pga3dVector] = behinds.ask(directions.map(SkyQuestion(_)), eye)

  def illuminance(normals: ArraySeq[Pga3dVector], height: Double = 0): ArraySeq[Pga3dVector] = {
    illuminances.ask(normals.map(SkyQuestion(_)), Pga3dPoint(0, height, 0))
  }

  /** on level ground */
  def lux(height: Double = 0): (direct: Double, sky: Double) = {
    val ofSky = illuminance(ArraySeq(up), height).head
    val direct = sky.lights.map(light => luminance(TestSky.vector(light.illuminance)) * Math.max(light.towards.y, 0))
    (direct.sum, luminance(ofSky))
  }

  /** what the air adds before a black thing */
  def air(ways: ArraySeq[(direction: Pga3dVector, metres: Double)], height: Double = 0): ArraySeq[Pga3dVector] = {
    airs.ask(questions(ways), Pga3dPoint(0, height, 0))
  }

  /** what the air leaves of the light of a thing */
  def left(ways: ArraySeq[(direction: Pga3dVector, metres: Double)], height: Double = 0): ArraySeq[Pga3dVector] = {
    lefts.ask(questions(ways), Pga3dPoint(0, height, 0))
  }

  /** the share, of green, for an eye anywhere */
  def leftFrom(eye: Pga3dPoint, ways: ArraySeq[(direction: Pga3dVector, metres: Double)]): ArraySeq[Double] = lefts.ask(questions(ways), eye).map(_.y)

  override def close(): Unit = scope.close()

  private def asker(answer: String): EnvironmentAsker = scope(new EnvironmentAsker(compiler, if (overcast != null) cloudy else sky, answer))

  /** from the eye, which stands half a metre over a whole one */
  private def questions(ways: ArraySeq[(direction: Pga3dVector, metres: Double)]): ArraySeq[SkyQuestion] = {
    ways.map(way => SkyQuestion(way.direction, roughness = 0f, place = Pga3dVector(0, 0.5, 0), way.metres.toFloat))
  }
}


object TestSky {
  /** a sixteenth of the usual picture */
  val detail: CloudsDetail = CloudsDetail(side = 512)
  /** in its air everything is seen where it stands */
  val straight: Planet = Planet.earth.copy(refractivity = 0)
  val up: Pga3dVector = Pga3dVector(0, 1, 0)
  /** so narrow a lobe is the sky itself */
  private val withoutDiscs = 1e-4f

  /** its pixels are a thousandth of the moon: the edge of a disc is as wide as a pixel */
  private def telescope(eye: Pga3dPoint): Viewpoint = {
    val camera = Camera(eye, Pga3dVector(0, 0, 1), up, Pga3dViewWindow.symmetric(fovY = 0.0045, aspect = 1))
    Viewpoint(eye, ArraySeq(ViewGroup(camera, x = 0, y = 0, width = 500, height = 500)))
  }

  /** degrees; the azimuth from the north to the east */
  def towards(azimuth: Double, elevation: Double): Pga3dVector = {
    val a = Math.toRadians(azimuth)
    val e = Math.toRadians(elevation)
    Pga3dVector(Math.cos(e) * Math.sin(a), Math.sin(e), -Math.cos(e) * Math.cos(a))
  }

  def vector(light: Illuminance): Pga3dVector = Pga3dVector(light.r, light.g, light.b)

  /** of light in the primaries of Rec. 709 */
  def luminance(light: Pga3dVector): Double = 0.2126 * light.x + 0.7152 * light.y + 0.0722 * light.z

  /** the colour temperature of light in the primaries of Rec. 709, by McCamy (1992) */
  def kelvin(light: Pga3dVector): Double = {
    val x = 0.4124 * light.x + 0.3576 * light.y + 0.1805 * light.z
    val y = luminance(light)
    val z = 0.0193 * light.x + 0.1192 * light.y + 0.9505 * light.z
    val n = (x / (x + y + z) - 0.3320) / (0.1858 - y / (x + y + z))
    449 * n * n * n + 3525 * n * n + 6823.3 * n + 5520.33
  }
}
