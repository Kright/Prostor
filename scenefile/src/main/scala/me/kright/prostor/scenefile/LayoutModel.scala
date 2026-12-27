package me.kright.prostor.scenefile

import me.kright.prostor.scenefile.LayoutJson.given

import scala.collection.immutable.{ArraySeq, SortedMap}

/** What many things of a [[Layout]] are: a name for a file and for what is changed in it. A car of two colours is two models.
 *
 * @param file      of glTF, from the folder of the layout, with `/`: [[Layout.fileOf]]
 * @param materials by their names in the file */
final case class LayoutModel(name: String, file: String, materials: SortedMap[String, LayoutMaterial] = SortedMap.empty,
                             lamps: ArraySeq[LayoutLamp] = ArraySeq.empty) extends LayoutLine derives CanEqual {
  LayoutChecks.check(!name.isBlank)("a model without a name")
  LayoutChecks.check(!file.isBlank)(s"$this has an empty name of a file")
  LayoutChecks.check(!file.contains('\\'))(s"$this has the file '$file': write it with /, so that it is found on every system")
  LayoutChecks.check(!LayoutChecks.isWhole(file))(s"$this has the file '$file': write it from the folder of the layout, '../props/post.glb', so that it is found on another machine")

  protected override def write: String = LayoutJson.write(this)

  override def toString: String = s"the model '$name'"
}


object LayoutModel {
  given CanEqual[LayoutModel | Null, Null] = CanEqual.derived
}
