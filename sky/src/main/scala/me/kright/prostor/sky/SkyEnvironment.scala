package me.kright.prostor.sky

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{DirectionalLight, Environment, Viewpoint}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuUntypedAddress

import scala.collection.immutable.ArraySeq

/** The air of a planet lit by the sun, the moon and the night. Its tables are computed inside [[write]] when what they depend on is
 * another than before; so it is called between the brackets of a list. One thread at a time. Every list counts on the tables of those
 * that came before it, and a submit out of that order is refused. */
final class SkyEnvironment(compiler: ShaderCompiler, var planet: Planet = Planet.earth)(using VulkanDevice)
  extends Environment, AutoCloseable {
  /** where the sun, the moon and the planets stand, under the horizon too; the air shows them higher; the phase of the moon follows from it and the sun */
  var heavens: Heavens = Heavens(sun = Pga3dVector(0, 1, 0))

  /** What a [[StarPoints]] draws beside the planets of [[heavens]], in any order; by default none. It is read when it is another array than before. */
  var stars: FlatArray[Star] = StarPoints.none

  /** the face of the moon; by default an even disc */
  var moonMap: MoonMap = MoonMap.even

  /** only for [[moonAdaptation]] */
  private var white: Double = Double.PositiveInfinity

  /** How far an eye is used to the light of the moon where it sees that: 1 for so far that the face of the moon is seen by night, 0 for its cd/m² as they are, a white disc in a
   * halo. What the moon shines on is lit by the cd/m² in any case. */
  var moonAdaptation: Double = SkyEnvironment.usualMoonAdaptation

  private val scope = new CloseableScope
  private[sky] val programs = scope.addOrCloseScope(new SkyPrograms(compiler))
  private val air = scope.addOrCloseScope(new AirTables(programs))
  /** one for each height that a list reads at once */
  private val eyes = scope.addOrCloseScope(new VulkanHeldPool[EyeTables](() => new EyeTables(programs, air), _ => forget()))
  private val faces = scope.addOrCloseScope(new MoonFaces)
  private val order = new VulkanListOrder
  private var last: EyeTables | Null = null

  override val glsl: GlslPiece = SkyEnvironment.glsl

  /** What the air has left of the sun and the moon at the height of the last [[write]], before the first one at 0; the brighter one first, what
   * gives less than a ten-thousandth of it is left out. There is always one, dark if both are under the horizon. */
  override def lights: ArraySeq[DirectionalLight] = {
    val tables = last
    if (tables == null) SkyEnvironment.lightsAt(planet, heavens) else tables.lights
  }

  /** of the last [[write]] */
  private[sky] def data: SkyData = last.nn.data

  /** [[lights]] are those of a picture */
  def isWritten: Boolean = last != null

  override def below: Environment | Null = null

  override def expose(white: Double): Unit = this.white = white

  override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress = {
    val height = viewpoint.origin.y
    val sun = heavens.sun
    val moon = heavens.towardsMoon
    requireUnit(sun)
    if (moon != null) requireUnit(moon)

    order.next(list)
    if (programs.areOther()) forget()
    air.prepare(list, planet)
    val face = faces.of(heavens, moonMap, stars, planet, viewpoint.pixelAngle, hasDiscs = viewpoint.nearGroups.isEmpty)
    val tables = tablesFor(list, sun, moon, height)
    eyes.give(tables, list)
    tables.show(list, planet, sun, moon, height, face)
    last = tables
    tables.showMoon(white, moonAdaptation)
    list.write(tables.data).untyped
  }

  override def close(): Unit = scope.close()

  /** what a list that was given up has not computed others may stand on */
  private def forget(): Unit = {
    air.forget()
    var i = 0
    while (i < eyes.size) {
      eyes(i).forget()
      i += 1
    }
  }

  private def tablesFor(list: VulkanCommandList, sun: Pga3dVector, moon: Pga3dVector | Null, originHeight: Double): EyeTables = {
    var i = 0
    while (i < eyes.size) {
      if (eyes(i).isLike(planet, sun, moon, originHeight)) return eyes(i)
      i += 1
    }
    eyes.freeFor(list)
  }

  // `require` would make an object of its message every frame
  private def requireUnit(towards: Pga3dVector): Unit = {
    if (!(Math.abs(towards.norm - 1) < 1e-6)) throw new IllegalArgumentException(s"the direction to the sun or the moon is a unit vector: $towards")
  }
}


object SkyEnvironment {
  /** the same for all of them, so passes may be compiled before there is one */
  val glsl: GlslPiece = SkyGlsl.sky

  /** the face of the moon is seen and a small halo stays */
  inline val usualMoonAdaptation = 0.8

  /** [[SkyEnvironment.lights]] for who has no device
   *
   * @param height of the origin, as `y` of a viewpoint */
  def lightsAt(planet: Planet, heavens: Heavens, height: Double = 0): ArraySeq[DirectionalLight] = {
    SkyState(planet, heavens.sun, heavens.towardsMoon, height).lights
  }
}
