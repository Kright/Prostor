package me.kright.prostor.scene.pipeline

import me.kright.prostor.model.Material
import me.kright.prostor.scene.{MaterialCoverage, MaterialType, MaterialVariant}
import me.kright.prostor.scene.gpu.MaterialTable

import scala.collection.immutable.ArraySeq

/** What pipelines are made for: a [[DrawBucket]] without what any of them draws. */
private[scene] final case class DrawKind(materialType: String, coverage: MaterialCoverage, variant: MaterialVariant = MaterialVariant.Plain) derives CanEqual


private[scene] object DrawKind {
  /** what every scene is ready to draw */
  val first: DrawKind = DrawKind(MaterialTable.standard, MaterialCoverage.Opaque)

  def of(materialType: MaterialType[?], material: Material): DrawKind = DrawKind(materialType.name, MaterialCoverage.of(material), MaterialVariant.of(material))

  /** all of a type */
  def allOf(typeName: String): ArraySeq[DrawKind] =
    for (coverage <- ArraySeq.from(MaterialCoverage.values); variant <- MaterialVariant.allOf(coverage)) yield DrawKind(typeName, coverage, variant)
}
