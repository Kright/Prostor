package me.kright.prostor.engine

import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.tone.DisplayCanvas
import me.kright.prostor.view.{DisplayArea, Viewpoint}
import me.kright.prostor.light.{LightMaps, LightSettings}
import me.kright.prostor.scene.SceneView
import me.kright.prostor.vulkan.*

import java.lang.foreign.MemorySegment
import scala.collection.immutable.ArraySeq

/** One picture of the [[ProstorApp.scene]] from any place, on its way from the GPU; the windows show nothing of it. The light, the shadows and the mirrors are drawn anew for it in one list
 * beside the frames, so it holds up one of them. It has no passes of the program, no glare and no eye that gets used to the dark. After a `draw`, once [[ProstorApp.isWorldReady]].
 *
 * @param viewpoint its groups are inside `width` × `height` pixels
 * @param exposure per cd/m²
 * @param view     numbers in place of light, once `app.scene.views.isReady` */
final class SceneShot(app: ProstorApp, viewpoint: Viewpoint, width: Int, height: Int, exposure: Double, view: SceneView | Null = null) extends AutoCloseable {
  import app.given

  private val scope = new CloseableScope
  private val pixels = scope(new VulkanReadback("shot", width * height * 4L))
  scope.closeOnFailure(draw())

  /** four bytes a pixel, encoded for a display of sRGB; never waits, null until the GPU has answered */
  def ready: MemorySegment | Null = pixels.ready

  def await(): MemorySegment = pixels.await()

  override def close(): Unit = scope.close()

  private def draw(): Unit = {
    val settings = app.drawnSettings
    val canvas = scope.addOrCloseScope(new DisplayCanvas("shot", app.plainTone, ArraySeq(DisplayArea(0, 0, width, height)), settings.samples, settings.color))
    val maps = scope.addOrCloseScope(new LightMaps(app.lighting, SceneShot.atOnce(settings)))
    canvas.exposure = exposure
    val views = app.scene.views
    app.device.queue.run("shot") { list =>
      canvas.begin(list)
      val draws = app.drawSolid(list, viewpoint, canvas.picture, maps, exposure)
      app.drawBlended(list, draws)
      if (view != null) views.draw(list, draws, view, app.lighting.drawn)
      canvas.finish(list, viewpoint)
      if (view != null) views.paint(list, new WindowPasses("shot/view").into(canvas.shown(0), 0))
      list.read(canvas.shown(0).whole, pixels)
    }
    if (view != null && !app.isViewDrawn) views.rest()
  }
}


private object SceneShot {
  /** the maps of a frame come one after another, and there is no next frame here */
  private def atOnce(settings: AppSettings): LightSettings = {
    val lamps = settings.light.lamps
    settings.light.copy(lamps = if (lamps == null) null else lamps.copy(texelsAFrame = Int.MaxValue))
  }
}
