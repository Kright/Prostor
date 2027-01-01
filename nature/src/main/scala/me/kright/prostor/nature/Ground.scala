package me.kright.prostor.nature

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.{LodLimits, MeshPart, Model, Node}
import me.kright.prostor.nature.ground.{GroundMaterial, GroundPatches, PictureMaker, PlotBorders, PlotMaterials, RayGround}
import me.kright.prostor.scene.{MaterialType, ViewKind}
import me.kright.prostor.view.Viewpoint
import me.kright.prostor.vulkan.VulkanBuffer
import me.kright.prostor.vulkan.struct.GpuAddress

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** A [[Land]] as it is seen, to some 10 km from the eye. The app has to know its materials: `types = Ground.types`. Closed with the app.
 *
 * @param pictures made beside the loop */
final class Ground(app: ProstorApp, val land: Land, startLook: GroundLook = GroundLook(), private[nature] val pictures: Arena ?=> GroundPictures = Ground.pictures) extends AutoCloseable {
  import app.given

  /** for what else is drawn on the land; they follow with the ground */
  val windows: GroundWindows = new GroundWindows(app, land)
  private val loaded: LoadedModel = app.build("ground", GroundPatches.placements) {
    Model(Node("ground", parts = ArraySeq(MeshPart(GroundPatches.mesh, GroundMaterial.of(pictures), limits = LodLimits(most = 1)))))
  }
  app.scene.show(loaded.root, isShown = false)
  private val painted = app.scope(new VulkanBuffer[GroundPaint]("ground/paint", 1))
  private val borders: PlotBorders | Null = if (land.plots.isEmpty) null else new PlotBorders(app, land)
  private val patches = new GroundPatches(app.scene, loaded.root, if (borders == null) null else borders.cut, windows)
  private var shownLook: GroundLook | Null = null
  private var shownPaint: GroundPaint | Null = null
  private var forRays: RayGround | Null = null
  app.scope.onClose(closeRays())

  /** For a material of your own that goes over into the land: see [[NatureGlsl.paint]]. Black until [[isReady]]. */
  val paint: GpuAddress[GroundPaint] = painted.address

  var look: GroundLook = startLook

  /** Once a frame, before the draw. */
  def follow(viewpoint: Viewpoint): Unit = {
    windows.look = look
    windows.follow(viewpoint)
    val model = loaded.model
    if (model != null) {
      if (shownLook == null) {
        // rays would meet the mesh as it is before its vertices are moved
        app.scene.seenIn(loaded.root, ViewKind.Display, ViewKind.Mirror, ViewKind.Shadow)
        app.scene.show(loaded.root)
      }
      if (shownLook == null || shownLook.nn != look) {
        val parameters = model.parameters("ground", GroundMaterial.materialType)
        val value = parameters.value.of(look, land.limits, windows.address)
        app.scene.change(parameters, value)
        if (borders != null) borders.paint = value
        app.device.uploads.write(painted.all)(_ => value)
        shownLook = look
        shownPaint = value
      }
      if (borders != null) borders.follow()
      patches.follow(viewpoint.position.x, viewpoint.position.z)
      followRays(viewpoint)
    }
  }

  private def followRays(viewpoint: Viewpoint): Unit = {
    val isSeen = look.isSeenByRays && hasRays
    if (isSeen && forRays == null) forRays = new RayGround(app, land, windows)
    val made = forRays
    if (made != null) {
      if (isSeen) made.follow(viewpoint.position.x, viewpoint.position.z, shownPaint.nn) else closeRays()
    }
  }

  private def closeRays(): Unit = {
    val made = forRays
    forRays = null
    if (made != null) made.close()
  }

  private def hasRays: Boolean = {
    val rays = app.rays
    rays != null && rays.refusal == null && app.drawnSettings.rays.perPixel > 0
  }

  /** whether it is there, as fine as it will be */
  def isReady: Boolean = shownLook != null && windows.isReady && (borders == null || borders.isReady) && (if (look.isSeenByRays && hasRays) forRays != null && forRays.nn.isReady else true)

  override def close(): Unit = {
    closeRays()
    if (borders != null) borders.close()
    loaded.close()
    painted.close()
    windows.close()
  }
}


object Ground {
  val types: ArraySeq[MaterialType[?]] = ArraySeq(GroundMaterial.materialType, PlotMaterials.cutType, PlotMaterials.rimType)

  /** by numbers: nothing to load */
  def pictures(using Arena): GroundPictures = PictureMaker.all
}
