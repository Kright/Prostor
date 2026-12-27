package me.kright.prostor.smoke

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.prostor.view.{DirectionalLight, Environment, OpenableEnvironment, Viewpoint}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.struct.GpuUntypedAddress
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanCommandList, VulkanDevice}

import scala.collection.immutable.ArraySeq

/** Smoke in the air of another environment. It may be made before there is a device, and it moves without one: [[source]], [[body]] and [[advance]] ask for none.
 *
 * @param lamps functions of the light of lamps in the air and of what things hide of the sun there, `LightGlsl.airLight`; another one gives the functions of `EnvironmentGlsl.noLamps`.
 *              With them each list calls [[drawLit]] */
final class Smoke(override val below: Environment, val lamps: GlslPiece | Null = null) extends OpenableEnvironment {
  private var chosen = SmokeSettings()
  private val motion = new SmokeMotion(chosen.mostPuffs)
  private var opened: SmokeEnvironment | Null = null

  /** holds from the next frame on */
  def settings: SmokeSettings = chosen

  def settings_=(settings: SmokeSettings): Unit = {
    chosen = settings
    motion.mostPuffs = settings.mostPuffs
    val environment = opened
    if (environment != null) environment.settings = settings
  }

  /** m/s, 5 m over the ground and higher; less below */
  def wind: Pga3dVector = motion.air.wind

  def wind_=(wind: Pga3dVector): Unit = motion.air.wind = wind

  /** what smoke lies on; at height 0 until another is set */
  def ground: SmokeGround = motion.air.ground

  def ground_=(ground: SmokeGround): Unit = motion.air.ground = ground

  /** how many balls the smoke is made of now */
  def puffCount: Int = motion.size

  def source(kind: SmokeKind): SmokeSource = motion.source(kind)

  /** Boxes are in the axes of the pose it is told by [[SmokeBody.move]].
   *
   * @param cabin has no smoke inside: for a car somebody looks out of. The two nearest to an eye count */
  def body(box: Pga3dAABB, cabin: Pga3dAABB | Null = null): SmokeBody = motion.body(box, cabin)

  /** The smoke goes on by so much time, after its sources and bodies were told where they are at the end of it. However the time is cut, it is the same smoke. */
  def advance(seconds: Double): Unit = motion.advance(seconds)

  /** no smoke, as at the start: after a jump in time */
  def reset(): Unit = motion.reset()

  override val glsl: GlslPiece = SmokeGlsl.environment(below.glsl)

  override def lights: ArraySeq[DirectionalLight] = below.lights

  override def open(compiler: ShaderCompiler, top: Environment)(using VulkanDevice): Unit = {
    if (opened != null) throw new IllegalStateException("this smoke is of another program already: make one for each")
    val environment = new SmokeEnvironment(motion, below, lamps, compiler)
    environment.settings = chosen
    opened = environment
  }

  override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress = {
    ofDevice.write(list, viewpoint)
  }

  /** For smoke made with `lamps`: after each `Scene.select` of a list, once its lamps and maps of shadows are written and before anything is drawn that is seen through the air,
   * mirrors too */
  override def drawLit(list: VulkanCommandList, light: GpuUntypedAddress): Unit = if (lamps != null) ofDevice.draw(list, light)

  override def close(): Unit = {
    val environment = opened
    opened = null
    if (environment != null) environment.close()
  }

  private def ofDevice: SmokeEnvironment = {
    val environment = opened
    if (environment == null) throw new IllegalStateException("this smoke has no device yet: give it to a ProstorApp as its `environment`, or to an EnvironmentStack; one that stands over it names it as its `below`")
    environment
  }
}
