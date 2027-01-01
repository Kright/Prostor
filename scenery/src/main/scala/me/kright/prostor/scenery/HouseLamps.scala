package me.kright.prostor.scenery

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.scene.SceneNode
import me.kright.prostor.scenery.houses.{HouseLight, HouseMaterial}
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.vulkan.VulkanBuffer
import me.kright.prostor.vulkan.struct.GpuAddress

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** The light behind the windows of houses, by the hour and by how dark it is: [[HouseLayer]] has one of its own, and a program that places a [[HouseModel]] makes one for all of them. */
final class HouseLamps(app: ProstorApp) extends SceneryLife {
  import app.given

  /** it belongs to the app, for frames on their way still read it when this one is closed */
  private val light = app.scope(new VulkanBuffer[HouseLight]("city/houses/light", 1))
  val address: GpuAddress[HouseLight] = light.address
  private val houses = new ToldMaterials(app, HouseMaterial.materialType)(_.copy(light = address, isShining = 1))
  private var shown = HouseLight.day
  private val coming = ArrayBuffer.empty[LoadedModel]
  send()

  override def arrived(cell: ShownCell, nodes: ArraySeq[SceneNode]): Unit = houses.tell(nodes)

  /** a [[HouseModel]] that a program has built; it may still be on its way */
  def light(house: LoadedModel): Unit = coming += house

  override def follow(view: Viewpoint, dt: Double, hour: Double): Unit = {
    coming.filterInPlace { house =>
      val model = house.model
      if (model != null) houses.tell(model)
      model == null && !house.isClosed
    }
    val now = HouseLight.of(hour, lux = app.environment.lights.map(_.illuminance.g).maxOption.getOrElse(0.0))
    if (now != shown) {
      shown = now
      send()
    }
  }

  private def send(): Unit = {
    val sent = shown
    app.device.uploads.write(light.all)(_ => sent)
  }
}
