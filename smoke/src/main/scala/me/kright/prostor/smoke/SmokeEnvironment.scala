package me.kright.prostor.smoke

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{DirectionalLight, Environment, EnvironmentGlsl, Illuminance, Viewpoint}
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuUntypedAddress

import scala.collection.immutable.ArraySeq

/** Smoke in the air of another environment, lit by the first of its lights. Its tables are computed inside [[write]], or with lamps inside [[draw]], anew for each viewpoint
 * of a list. One thread at a time.
 *
 * @param below stays with who made it
 * @param lamps see [[Smoke]] */
private[smoke] final class SmokeEnvironment(motion: SmokeMotion, override val below: Environment, lamps: GlslPiece | Null, compiler: ShaderCompiler)(using VulkanDevice)
  extends Environment, AutoCloseable {
  var settings: SmokeSettings = SmokeSettings()

  private val scope = new CloseableScope
  private val programs = scope.addOrCloseScope(new SmokePrograms(compiler, below.glsl, if (lamps == null) EnvironmentGlsl.noLamps else lamps))
  private val noise = scope.addOrCloseScope(new SmokeNoise(programs.noise))
  /** one for each viewpoint of a list */
  private[smoke] val drawers = scope.addOrCloseScope(new VulkanHeldPool[SmokeDrawer](() => new SmokeDrawer(motion, programs, noise, hasLamps = lamps != null), forget))
  private val order = new VulkanListOrder
  /** what [[write]] has left to [[draw]], and the list it is for */
  private var waiting: SmokeDrawer | Null = null
  private var waitingFor: VulkanCommandList | Null = null

  override val glsl: GlslPiece = SmokeGlsl.environment(below.glsl)

  override def lights: ArraySeq[DirectionalLight] = below.lights

  override def write(list: VulkanCommandList, viewpoint: Viewpoint): GpuUntypedAddress = {
    requireDrawn()
    val data = below.write(list, viewpoint)
    if (motion.size == 0) return list.write(NoSmokeSeen(data, count = 0)).untyped

    order.next(list)
    val drawer = drawers.freeFor(list)
    drawers.give(drawer, list)
    val lit = lights
    val seen = drawer.write(list, viewpoint, settings, data, if (lit.isEmpty) SmokeEnvironment.noSun else lit(0))
    if (drawer.isWaiting) {
      if (lamps == null) drawer.fill(list)
      else {
        waiting = drawer
        waitingFor = list
      }
    }
    seen
  }

  /** see [[Smoke.drawLit]] */
  def draw(list: VulkanCommandList, light: GpuUntypedAddress): Unit = {
    if (lamps == null) throw new IllegalStateException("this smoke was made without the functions of lamps and is drawn already")
    val drawer = waiting
    if (drawer == null) return
    if (waitingFor ne list) throw new IllegalStateException("smoke is drawn into another list than the one it was written for")
    waiting = null
    drawer.fill(list, light)
  }

  private def requireDrawn(): Unit = if (waiting != null) {
    waiting = null
    throw new IllegalStateException("smoke that lamps shine into was not drawn: call `drawLit` of its EnvironmentStack after each Scene.select, once the lamps of the list are written")
  }

  override def close(): Unit = scope.close()

  private def forget(givenUp: VulkanCommandList): Unit = {
    if (waitingFor eq givenUp) waiting = null
    noise.forget()
  }
}


private object SmokeEnvironment {
  private val noSun = DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0))
}
