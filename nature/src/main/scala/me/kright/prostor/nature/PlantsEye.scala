package me.kright.prostor.nature

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.nature.plant.PlantsEyeView
import me.kright.prostor.view.GpuPlaces.{insideMetre, wholeMetres}
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.vulkan.VulkanBuffer
import me.kright.prostor.vulkan.struct.GpuAddress

/** Where plants are seen from: by it each version of one goes over into the next, and no switch is seen.
 * One for all plants of a program's own, told to them by [[Plants.blow]]; [[Woods]] has its own. Closed with the app.
 *
 * @param detail that of the `NodeLod` of these plants, if they have one */
final class PlantsEye(app: ProstorApp, var detail: Double = 1) {
  import app.given

  private val view = app.scope(new VulkanBuffer[PlantsEyeView]("nature/plants eye", 1))
  tell(Pga3dPoint(0, 0, 0), allowed = 0)

  private[nature] val address: GpuAddress[PlantsEyeView] = view.address

  /** Once a frame, before the draw: with the viewpoint of that. */
  def follow(viewpoint: Viewpoint): Unit = tell(viewpoint.sizesFrom, viewpoint.sizeAngle * app.drawnSettings.lodPixels / detail)

  private def tell(place: Pga3dPoint, allowed: Double): Unit =
    app.device.uploads.write(view.all)(_ => PlantsEyeView(place.wholeMetres, allowed.toFloat, place.insideMetre))
}
