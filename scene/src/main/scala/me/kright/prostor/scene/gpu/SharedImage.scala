package me.kright.prostor.scene.gpu

import me.kright.prostor.model.TexelImage
import me.kright.prostor.scene.given

/** By what images are one on the card: the same [[TexelImage.content]] with as many levels; without a content the object itself. */
private[scene] final case class SharedImage(identity: AnyRef, levelCount: Int) {
  override def equals(other: Any): Boolean = other match {
    case that: SharedImage => levelCount == that.levelCount && identity.equals(that.identity)
    case _ => false
  }
}


private[scene] object SharedImage {
  def of(image: TexelImage): SharedImage = {
    val content = image.content
    SharedImage(if (content == null) image else content, image.levels.size)
  }
}
