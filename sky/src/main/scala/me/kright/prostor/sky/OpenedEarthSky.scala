package me.kright.prostor.sky

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.Environment
import me.kright.prostor.vulkan.{ShaderCompiler, VulkanDevice}

/** What an [[EarthSky]] has on a device.
 *
 * @param top    the environment that its stars are seen through
 * @param detail null for a sky that never has clouds */
private[sky] final class OpenedEarthSky(compiler: ShaderCompiler, top: Environment, planet: Planet, detail: CloudsDetail | Null)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  val sky: SkyEnvironment = scope.addOrCloseScope(new SkyEnvironment(compiler, planet))
  val cloudy: CloudySky | Null = if (detail == null) null else scope.addOrCloseScope(new CloudySky(sky, compiler, detail))
  private var madeStars: StarPoints | Null = null

  /** made when they are first asked for: a sky without any has no shaders of theirs */
  def stars: StarPoints = {
    var made = madeStars
    if (made == null) {
      made = scope(new StarPoints(compiler, top, sky))
      madeStars = made
    }
    made
  }

  override def close(): Unit = scope.close()
}
