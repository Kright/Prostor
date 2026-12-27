package me.kright.prostor.importer.cache

import me.kright.prostor.model.TexelImage

import java.lang.foreign.MemorySegment
import scala.collection.immutable.ArraySeq

/** What [[ImageCache]] writes into its files beside the texels: whose they are and a checksum of each level, the largest first. */
private[importer] object ImageSeal {
  /** of the key and value data of KTX2 */
  val key = "prostorSeal"

  def of(content: String, image: TexelImage): String =
    (content +: image.levels.map(checksum)).mkString(" ")

  /** @param image without the levels before `first` of what was sealed */
  def isOf(seal: String, content: String, image: TexelImage, first: Int): Boolean = {
    val told = seal.split(' ')
    told.length == 1 + first + image.levels.size && told(0) == content && image.levels.indices.forall(i => told(1 + first + i) == checksum(image.levels(i)))
  }

  private def checksum(level: MemorySegment): String = f"${Checksum.of(ArraySeq(level))}%08x"
}
