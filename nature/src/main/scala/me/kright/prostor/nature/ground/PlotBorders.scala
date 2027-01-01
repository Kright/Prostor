package me.kright.prostor.nature.ground

import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.loading.LoadedModel
import me.kright.prostor.model.{LodLimits, MeshPart, Model, Node}
import me.kright.prostor.nature.{GroundPaint, Land}
import me.kright.prostor.scene.{NodeLod, SceneNode, ViewKind}

import scala.collection.immutable.ArraySeq

/** What a land with plots has beside its whole patches. */
private[nature] final class PlotBorders(app: ProstorApp, land: Land) extends AutoCloseable {
  private val patches: LoadedModel = app.build("ground at plots", GroundPatches.placements) {
    Model(Node("ground", parts = ArraySeq(MeshPart(GroundPatches.mesh, PlotMaterials.cut, limits = LodLimits(most = 1)))))
  }
  private val rim: LoadedModel = app.build("rim")(new PlotRim(land).model)
  var paint: GroundPaint | Null = null
  private var shown: GroundPaint | Null = null
  app.scene.show(patches.root, isShown = false)
  app.scene.show(rim.root, isShown = false)

  /** a stand for each patch */
  def cut: SceneNode = patches.root

  def isReady: Boolean = shown != null

  /** in each frame, once there is a [[paint]] */
  def follow(): Unit = if ((paint ne shown) && patches.isLoaded && rim.isLoaded) {
    app.scene.change(patches.model.nn.parameters("ground", PlotMaterials.cutType), paint.nn)
    app.scene.change(rim.model.nn.parameters("rim", PlotMaterials.rimType), paint.nn)
    if (shown == null) {
      // where a ray would meet them they are not
      app.scene.seenIn(patches.root, ViewKind.Display, ViewKind.Mirror, ViewKind.Shadow)
      app.scene.seenIn(rim.root, ViewKind.Display, ViewKind.Mirror)
      app.scene.lod(rim.root, NodeLod(band = 0, distances = PlotRim.distances))
      app.scene.show(patches.root)
      app.scene.show(rim.root)
    }
    shown = paint
  }

  override def close(): Unit = {
    rim.close()
    patches.close()
  }
}
