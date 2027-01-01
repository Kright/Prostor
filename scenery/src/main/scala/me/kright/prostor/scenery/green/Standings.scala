package me.kright.prostor.scenery.green

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.importer.ModelSource
import me.kright.prostor.loading.{PartFile, PartThing}
import me.kright.prostor.model.Placement

import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.collection.mutable.ArrayBuffer

/** Places by the model that stands there, gathered one after another. */
final class Standings {
  private val ofModels = mutable.LinkedHashMap.empty[ModelSource, ArrayBuffer[Placement]]

  def add(model: ModelSource, place: Placement): Unit = ofModels.getOrElseUpdate(model, ArrayBuffer.empty) += place

  def count: Int = ofModels.values.iterator.map(_.size).sum

  def placesOf(model: ModelSource): ArraySeq[Placement] = ofModels.get(model).fold(ArraySeq.empty[Placement])(_.to(ArraySeq))

  def things: ArraySeq[PartThing] = ofModels.iterator.map((model, places) => PartFile(model, FlatArray.from(places.to(ArraySeq)))).to(ArraySeq)
}
