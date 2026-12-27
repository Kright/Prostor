package me.kright.prostor.smoke

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.*
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** smoke over an environment, asked by the CPU
 *
 * @param below black by default
 * @param lamps null for smoke made without the functions of lamps */
private[smoke] final class TestSmoke(motion: SmokeMotion, compiler: ShaderCompiler, below: Environment = TestSmoke.black, lamps: TestLamps | Null = null, settings: SmokeSettings = SmokeSettings())(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val environment: SmokeEnvironment = scope(new SmokeEnvironment(motion, below, if (lamps == null) null else TestLamps.glsl, compiler))
  environment.settings = settings
  private val drawn = if (lamps == null) environment else lamps.around(environment)
  private val leaves = scope(new EnvironmentAsker(compiler, drawn, EnvironmentAsker.left))
  private val gives = scope(new EnvironmentAsker(compiler, drawn, EnvironmentAsker.air))

  /** what is left of a light at the end of a way, by red, green and blue */
  def left(viewpoint: Viewpoint, ways: ArraySeq[SkyQuestion]): ArraySeq[Pga3dVector] = leaves.askFrom(ArraySeq(viewpoint), ways).head

  /** what the smoke of a way gives itself, cd/m² */
  def given_(viewpoint: Viewpoint, ways: ArraySeq[SkyQuestion]): ArraySeq[Pga3dVector] = gives.askFrom(ArraySeq(viewpoint), ways).head

  override def close(): Unit = scope.close()
}


private[smoke] object TestSmoke {
  def black: PlainEnvironment = new PlainEnvironment(sky = Radiance(0, 0, 0), ground = Radiance(0, 0, 0), sun = DirectionalLight(Pga3dVector.y, Illuminance(0, 0, 0)))

  /** a display a radian high, 1280 x 800, that looks along z */
  def display(eye: Pga3dPoint): Viewpoint = {
    val pose: Pga3dMotor = Pga3dTranslator.addVector(eye - Pga3dPoint(0, 0, 0)).toMotor
    Viewpoint(eye, ArraySeq(ViewGroup(Camera(pose, fovY = 1, aspect = 1.6), x = 0, y = 0, width = 1280, height = 800)))
  }

  /** @param right with `up` the tangents of the angles */
  def way(viewpoint: Viewpoint, right: Double, up: Double, metres: Double): SkyQuestion = {
    SkyQuestion(Pga3dVector(-right, up, 1).normalizedByNorm, place = viewpoint.position - viewpoint.origin, metres = metres.toFloat)
  }
}
