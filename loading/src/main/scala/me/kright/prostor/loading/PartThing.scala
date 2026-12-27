package me.kright.prostor.loading

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.importer.ModelSource
import me.kright.prostor.model.{Model, Placement}

import java.lang.foreign.Arena
import java.nio.file.Path
import scala.collection.immutable.ArraySeq

/** A model of a [[WorldPart]], and where it stands: a [[PartFile]] or a [[PartModel]]. */
sealed trait PartThing {
  /** in the world; they are read each time the part comes */
  def places: FlatArray[Placement]

  /** the largest that it stands at */
  private[loading] def scale: Double = (0 until places.size).iterator.map(places(_).scale).max
}


/** A model that the cache keeps: a file, or a [[ModelSource]] of the program. It is on the card once, however many parts name it, as fine as the nearest of them needs. */
final class PartFile private(private[loading] val model: Path | ModelSource, override val places: FlatArray[Placement]) extends PartThing


object PartFile {
  def apply(source: ModelSource, places: FlatArray[Placement]): PartFile = new PartFile(source, places)

  def apply(source: ModelSource, place: Placement): PartFile = PartFile(source, FlatArray.from(ArraySeq(place)))

  def apply(file: Path, places: FlatArray[Placement]): PartFile = new PartFile(file, places)

  def apply(file: Path, place: Placement = Placement.id): PartFile = PartFile(file, FlatArray.from(ArraySeq(place)))
}


/** What `make` makes, on another thread, each time the part comes; it is prepared as by `ProstorApp.build`, and always there whole; a [[PartFile]] of a
 * [[ModelSource]] is prepared once. */
final class PartModel(override val places: FlatArray[Placement])(private[loading] val make: Arena ?=> Model) extends PartThing


object PartModel {
  def apply(place: Placement = Placement.id)(make: Arena ?=> Model): PartModel = new PartModel(FlatArray.from(ArraySeq(place)))(make)
}
