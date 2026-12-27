package me.kright.prostor.remote

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.view.DisplayArea

import scala.collection.immutable.ArraySeq

/** What a [[RemoteTool]] may be told: its schema, and how it is read out of a question.
 *
 * @param about for who asks: what it means, in what units, and what is taken without it
 * @param read  None when it is something else than `wanted` says */
final class RemoteParameter[T] private(val name: String, val about: String, val isRequired: Boolean, private[remote] val wanted: String,
                                       shape: ArraySeq[(String, Json)], private[remote] val read: Json => Option[T]) {
  private[remote] def schema: Json = Json.Fields(shape :+ ("description" -> Json.Text(about)))
}


object RemoteParameter {
  private inline val longestText = 20000
  private inline val mostPixels = 65536

  def text(name: String, about: String, isRequired: Boolean = false): RemoteParameter[String] =
    new RemoteParameter(name, about, isRequired, s"a text of $longestText letters at most",
      ArraySeq("type" -> Json.Text("string"), "maxLength" -> Json.Number(longestText)), {
        case Json.Text(value) if value.length <= longestText => Some(value)
        case _ => None
      })

  /** one of a few words */
  def choice(name: String, about: String, values: ArraySeq[String], isRequired: Boolean = false): RemoteParameter[String] =
    new RemoteParameter(name, about, isRequired, s"one of ${values.mkString(", ")}",
      ArraySeq("type" -> Json.Text("string"), "enum" -> Json.texts(values)), {
        case Json.Text(value) if values.contains(value) => Some(value)
        case _ => None
      })

  def number(name: String, about: String, least: Double, most: Double, isRequired: Boolean = false): RemoteParameter[Double] =
    new RemoteParameter(name, about, isRequired, s"a number from $least to $most",
      ArraySeq("type" -> Json.Text("number"), "minimum" -> Json.Number(least), "maximum" -> Json.Number(most)), {
        case Json.Number(value) if value >= least && value <= most => Some(value)
        case _ => None
      })

  def whole(name: String, about: String, least: Int, most: Int, isRequired: Boolean = false): RemoteParameter[Int] =
    new RemoteParameter(name, about, isRequired, s"a whole number from $least to $most",
      ArraySeq("type" -> Json.Text("integer"), "minimum" -> Json.Number(least), "maximum" -> Json.Number(most)), {
        case Json.Number(value) if value == Math.rint(value) && value >= least && value <= most => Some(value.toInt)
        case _ => None
      })

  /** a place in the world, `[1, 1.7, -4]`; as far from zero as an eye may be */
  def point(name: String, about: String, isRequired: Boolean = false): RemoteParameter[Pga3dPoint] =
    new RemoteParameter(name, about, isRequired, "three numbers in metres, [x, y, z]",
      ArraySeq("type" -> Json.Text("array"), "items" -> Json.of("type" -> Json.Text("number")), "minItems" -> Json.Number(3), "maxItems" -> Json.Number(3)), {
        case Json.Items(ArraySeq(Json.Number(x), Json.Number(y), Json.Number(z))) if ArraySeq(x, y, z).forall(Math.abs(_) < 1e9) => Some(Pga3dPoint(x, y, z))
        case _ => None
      })

  /** a rectangle of pixels from the top left corner, `[x, y, width, height]` */
  def area(name: String, about: String, isRequired: Boolean = false): RemoteParameter[DisplayArea] =
    new RemoteParameter(name, about, isRequired, "four whole numbers, [x, y, width, height]",
      ArraySeq("type" -> Json.Text("array"), "items" -> Json.of("type" -> Json.Text("integer")), "minItems" -> Json.Number(4), "maxItems" -> Json.Number(4)), {
        case Json.Items(ArraySeq(Json.Number(x), Json.Number(y), Json.Number(width), Json.Number(height)))
          if ArraySeq(x, y, width, height).forall(value => value == Math.rint(value) && value >= 0 && value <= mostPixels) && width > 0 && height > 0 =>
          Some(DisplayArea(x.toInt, y.toInt, width.toInt, height.toInt))
        case _ => None
      })
}
