package me.kright.prostor.scene.gpu

import me.kright.prostor.model.{Material, TexelImage, Texture}
import me.kright.prostor.scene.given

import scala.collection.mutable

/** Which levels of its images a model is drawn with, when they are not those that its materials name. */
private[scene] final class ShownImages {
  private val byContent = mutable.HashMap[String, TexelImage]()

  /** what to draw for an image of a material */
  def of(image: TexelImage): TexelImage = {
    val content = image.content
    if (content == null) image else byContent.getOrElse(content, image)
  }

  def show(image: TexelImage): Unit = byContent(ShownImages.contentOf(image)) = image
}


private[scene] object ShownImages {
  /** how many maps of the standard ones are this image */
  def usesOf(material: Material, content: String): Int = {
    def one(texture: Texture | Null): Int = if (texture == null) 0 else texture.image match {
      case image: TexelImage if image.content != null && image.content == content => 1
      case _ => 0
    }

    one(material.baseColorMap) + one(material.normalMap) + one(material.surfaceMap) + one(material.emissionMap)
  }

  def contentOf(image: TexelImage): String = {
    val content = image.content
    if (content == null) throw new IllegalArgumentException(s"$image has no name of its content: nobody can tell of which image it has other levels")
    content
  }
}
