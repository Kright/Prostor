package me.kright.prostor.nature

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.{LodLimits, MeshPart, Model, Node, Placement}
import me.kright.prostor.nature.ground.PictureMaker
import me.kright.prostor.nature.water.{WaterFrame, WaterMaterial, WaterMesh, WaterSight, WaterWaves}
import me.kright.prostor.scene.{MaterialType, ViewKind}
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.vulkan.VulkanBuffer
import me.kright.prostor.vulkan.struct.FixedArray

import scala.collection.immutable.ArraySeq

/** A sea, or a pond, at the `water` of a [[Land]], to the horizon. Its surface is level and still for who swims, `land.water`: waves are in its light alone. The app has to know its material,
 * `types = Ground.types ++ Water.types`. Closed with the app.
 *
 * @param windows of the ground under it; they follow before it
 * @param wind    that raises its waves */
final class Water(app: ProstorApp, windows: GroundWindows, wind: Wind, startLook: WaterLook = WaterLook()) extends AutoCloseable {
  import app.given

  private val frame = new VulkanBuffer[WaterFrame]("nature/water", 1)
  private val waves = new WaterWaves
  private val wavesOfShader = FixedArray[Float, 168](waves.floats)
  private val sight = new WaterSight(windows.land)
  private var loaded: LoadedModel | Null = null
  private var isStarted, isShown = false
  app.scope(this)

  var look: WaterLook = startLook

  /** Once a frame, after the ground and before the draw. */
  def follow(viewpoint: Viewpoint): Unit = {
    wind.follow()
    val isWanted = look.isShown && windows.land.water > Double.NegativeInfinity
    if (isWanted && loaded == null) loaded = app.build("water")(Model(Node("water", parts = ArraySeq(MeshPart(WaterMesh(), WaterMaterial.of(look, PictureMaker.sand, Noise.texture), limits = LodLimits(most = 1))))))
    val made = loaded
    if (made != null && made.model != null) {
      if (!isStarted) begin(made)
      if (isShown != isWanted) {
        isShown = isWanted
        app.scene.show(made.root, isShown)
        app.scene.mirrors.level.height = Double.NaN
      }
      if (isWanted) stand(made, viewpoint)
    }
  }

  /** whether it is there, if there is to be any */
  def isReady: Boolean = isShown || !look.isShown || windows.land.water == Double.NegativeInfinity

  private def begin(made: LoadedModel): Unit = {
    isStarted = true
    isShown = true
    app.scene.seenIn(made.root, ViewKind.Display, ViewKind.Mirror, ViewKind.Ray)
    val parameters = made.model.nn.parameters("water", WaterMaterial.materialType)
    app.scene.change(parameters, parameters.value.copy(frame = frame.address))
  }

  private def stand(made: LoadedModel, viewpoint: Viewpoint): Unit = {
    // whole metres, for shaders count from there
    val (x, z) = (Math.rint(viewpoint.position.x), Math.rint(viewpoint.position.z))
    waves.follow(wind.x, wind.z, look.longest, wind.seconds, x, z)
    val swash = waves.swash
    app.scene.mirrors.level.height = if (look.mirror > 0 && sight.isSeen(viewpoint)) windows.land.water + swash else Double.NaN
    app.scene.mirrors.level.scale = look.mirror
    app.scene.move(made.root, Placement.at(x, windows.land.water + swash, z))
    val sand = GroundLook.ownOr(look.sand, windows.look.sand)
    app.device.uploads.write(frame.all)(_ => WaterFrame(look.deep, look.clear.toFloat, look.shallow, look.foam.toFloat, sand, swash.toFloat, x.toInt, z.toInt, waves.slopes.toFloat, waves.ripples.toFloat,
      windows.address, wind.address, app.scene.mirrors.level.address, wavesOfShader, waves.count))
  }

  override def close(): Unit = {
    if (isShown) app.scene.mirrors.level.height = Double.NaN
    if (loaded != null) loaded.nn.close()
    loaded = null
    frame.close()
  }
}


object Water {
  val types: ArraySeq[MaterialType[?]] = ArraySeq(WaterMaterial.materialType)
}
