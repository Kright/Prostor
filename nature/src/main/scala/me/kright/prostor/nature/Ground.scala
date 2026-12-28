package me.kright.prostor.nature

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.{LodLimits, MeshPart, Model, Node}
import me.kright.prostor.nature.ground.{GroundMaterial, GroundPatches, PictureMaker}
import me.kright.prostor.scene.{MaterialType, ViewKind}
import me.kright.prostor.view.Viewpoint

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** A [[Land]] as it is seen, to some 10 km from the eye. The app has to know its materials: `types = Ground.types`. Closed with the app.
 *
 * @param pictures made beside the loop */
final class Ground(app: ProstorApp, val land: Land, startLook: GroundLook = GroundLook(), private[nature] val pictures: Arena ?=> GroundPictures = Ground.pictures) extends AutoCloseable {
  /** for what else is drawn on the land; they follow with the ground */
  val windows: GroundWindows = new GroundWindows(app, land)
  private val loaded: LoadedModel = app.build("ground", GroundPatches.placements) {
    Model(Node("ground", parts = ArraySeq(MeshPart(GroundPatches.mesh, GroundMaterial.of(pictures), limits = LodLimits(most = 1)))))
  }
  app.scene.show(loaded.root, isShown = false)
  private val patches = new GroundPatches(app.scene, loaded.root, windows)
  private var shownLook: GroundLook | Null = null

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
        app.scene.change(parameters, parameters.value.of(look, land.limits, windows.address))
        shownLook = look
      }
      patches.follow(viewpoint.position.x, viewpoint.position.z)
    }
  }

  /** whether it is there, as fine as it will be */
  def isReady: Boolean = shownLook != null && windows.isReady

  override def close(): Unit = {
    loaded.close()
    windows.close()
  }
}


object Ground {
  val types: ArraySeq[MaterialType[?]] = ArraySeq(GroundMaterial.materialType)

  /** by numbers: nothing to load */
  def pictures(using Arena): GroundPictures = PictureMaker.all
}
