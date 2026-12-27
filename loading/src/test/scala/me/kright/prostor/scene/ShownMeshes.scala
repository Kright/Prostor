package me.kright.prostor.scene

import me.kright.prostor.model.Mesh

import scala.collection.immutable.ArraySeq

/** What a scene was given to draw. */
object ShownMeshes {
  /** of a node and all below it, as they came last: by a model or by levels of it. Their streams may be closed, the versions and `meshlets.firsts` are there */
  def of(node: SceneNode): ArraySeq[Mesh] = TestParts.withDescendants(node).flatMap(_.parts).map(_.mesh.streams.mesh).to(ArraySeq)
}
