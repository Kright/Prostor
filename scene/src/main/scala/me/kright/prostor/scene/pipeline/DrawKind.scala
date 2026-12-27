package me.kright.prostor.scene.pipeline

import me.kright.prostor.model.Material
import me.kright.prostor.scene.{MaterialCoverage, MaterialType}
import me.kright.prostor.scene.gpu.MaterialTable

import scala.collection.immutable.ArraySeq

/** What pipelines are made for: a [[DrawBucket]] without what any of them draws. */
private[scene] final case class DrawKind(materialType: String, coverage: MaterialCoverage, isThin: Boolean = false) derives CanEqual


private[scene] object DrawKind {
  /** what every scene is ready to draw */
  val first: DrawKind = DrawKind(MaterialTable.standard, MaterialCoverage.Opaque)

  def of(materialType: MaterialType[?], material: Material): DrawKind = DrawKind(materialType.name, MaterialCoverage.of(material), MaterialCoverage.isThin(material))

  /** all of a type */
  def allOf(typeName: String): ArraySeq[DrawKind] =
    for (coverage <- ArraySeq.from(MaterialCoverage.values); isThin <- if (coverage.isSolid) ArraySeq(false, true) else ArraySeq(false)) yield DrawKind(typeName, coverage, isThin)
}
