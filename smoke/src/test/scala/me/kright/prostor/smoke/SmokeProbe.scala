package me.kright.prostor.smoke

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{Environment, EnvironmentAsker, SkyQuestion, Viewpoint}
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** a number of the tables of smoke, asked by the CPU
 *
 * @param answer a `vec4` of GLSL for a place, `from.place` */
private[smoke] final class SmokeProbe(motion: SmokeMotion, compiler: ShaderCompiler, answer: String, below: Environment = TestSmoke.black, lamps: TestLamps | Null = null)(using VulkanDevice)
  extends AutoCloseable {
  private val scope = new CloseableScope
  val environment: SmokeEnvironment = scope(new SmokeEnvironment(motion, below, if (lamps == null) null else TestLamps.glsl, compiler))
  private val asker = scope(new EnvironmentAsker(compiler, if (lamps == null) environment else lamps.around(environment), answer))

  /** @param places of the world, m */
  def ask(viewpoint: Viewpoint, places: ArraySeq[Pga3dPoint]): ArraySeq[Pga3dVector] = {
    asker.askFrom(ArraySeq(viewpoint), places.map(place => SkyQuestion(Pga3dVector(0, 1, 0), place = place - viewpoint.origin))).head
  }

  override def close(): Unit = scope.close()
}
