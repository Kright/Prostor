package me.kright.prostor.loading

import me.kright.prostor.scene.GeometrySize

import scala.collection.immutable.ArraySeq

/** What a model takes of the limits of a scene at some grain.
 *
 * @param images    each once; other models may have the same
 * @param materials rows
 * @param objects   where it stands once */
private[loading] final case class StreamedSize(geometry: GeometrySize, images: ArraySeq[StreamedImage], materials: Int, objects: Int) derives CanEqual {
  def inScene: SceneSize = SceneSize(geometry, images.map(_.bytes).sum)
}


/** @param content by which the scene knows equal images, those with as many levels */
private[loading] final case class StreamedImage(content: String, levelCount: Int, bytes: Long) derives CanEqual


private[loading] object StreamedSize {
  given CanEqual[StreamedSize | Null, Null] = CanEqual.derived
}
