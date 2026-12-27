package me.kright.prostor.remote

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.view.DisplayArea
import me.kright.prostor.inspector.{ImageNumbers, ImageReader, ImageReading}
import me.kright.prostor.vulkan.{VulkanImage, VulkanImageUse}

import java.util.Locale
import scala.collection.immutable.ArraySeq

/** Any image of the device, and the numbers in it. */
private[remote] object ImageTool {
  private val label = RemoteParameter.text("image", "its name, or the letters it has and no other; without it the names of all")
  private val mip = RemoteParameter.whole("mip", "0 without it", 0, 16)
  private val layer = RemoteParameter.whole("layer", "0 without it", 0, 2047)
  private val part = RemoteParameter.area("part", "texels of the mip, all without it")
  private val black = RemoteParameter.number("black", "the number shown as black, in the unit of the answer; found in the image without it", -1e30, 1e30)
  private val white = RemoteParameter.number("white", "the number shown as white", -1e30, 1e30)
  private inline val mostNames = 400
  /** 16 bytes each on their way here */
  private inline val mostTexels = 2_100_000L

  def apply(app: ProstorApp): RemoteTool = RemoteTool("image",
    "Any image on the card as it was left by the last frame: the picture before the tone in cd/m², its depth in metres, maps of shadows, textures of models, images of the program's own passes; with the " +
      "least, the mean and the greatest of its numbers, and **where the first infinity or `nan` is, shown magenta**. Ask it when `picture` is wrong and `pixel` right, or to find the pass that has spoilt " +
      "an image: `frame` tells who writes which. Without `image`: the names there are.",
    ArraySeq(label, mip, layer, part, black, white)) { asked =>
    val all = imagesOf(app)
    asked.get(label) match {
      case None => RemoteAnswer(namesOf(all))
      case Some(name) =>
        val image = imageOf(all, name)
        val (itsMip, itsLayer) = (asked.get(mip).getOrElse(0), asked.get(layer).getOrElse(0))
        if (itsMip >= image.info.mipLevels || itsLayer >= image.arrayLayers) {
          throw new IllegalArgumentException(s"${image.label} has ${NodeText.counted(image.info.mipLevels, "mip")} and ${NodeText.counted(image.arrayLayers, "layer")}, which count from 0")
        }
        val (wide, high) = (image.info.widthAt(itsMip), image.info.heightAt(itsMip))
        val area = asked.get(part).getOrElse(DisplayArea(0, 0, wide, high))
        if (area.x + area.width > wide || area.y + area.height > high) throw new IllegalArgumentException(s"${image.label}: `part` goes beyond its $wide x $high texels")
        var step = 1
        while (Math.ceilDiv(area.width, step).toLong * Math.ceilDiv(area.height, step) > mostTexels) step += 1
        val unit = if (image.info.format.depth && image.label.startsWith(s"${app.picture.label}/")) ImageUnit.Metres(app.shownEyes.groups(0).cameras(0))
          else if ((image eq app.picture.color) || (image eq app.picture.resolved)) ImageUnit.Light(app.picture.scale)
          else ImageUnit.Stored
        new ImageAnswering(app, image, itsMip, itsLayer, area, step, unit, asked.get(black), asked.get(white))
    }
  }

  private def imagesOf(app: ProstorApp): ArraySeq[VulkanImage] =
    app.device.lifetimes.live.collect { case image: VulkanImage if image.rest == VulkanImageUse.Sampled => image }.sortBy(_.label)

  private def namesOf(images: ArraySeq[VulkanImage]): String = {
    val lines = images.take(mostNames).map(image => s"${image.label}: ${image.shape}")
    (lines ++ Option.when(images.length > mostNames)(s"and ${images.length - mostNames} more: ask by letters of a name")).mkString("\n")
  }

  /** the last made of a label */
  private def imageOf(images: ArraySeq[VulkanImage], name: String): VulkanImage = {
    val exact = images.filter(_.label == name)
    val alike = if (exact.nonEmpty) exact.takeRight(1) else images.filter(_.label.toLowerCase(Locale.ROOT).contains(name.toLowerCase(Locale.ROOT)))
    if (alike.length == 1) alike(0)
    else if (alike.isEmpty) throw new IllegalArgumentException(s"No image has \"$name\" in its name. There are\n${namesOf(images)}")
    else throw new IllegalArgumentException(s"\"$name\" is in the names of ${alike.length} images:\n${namesOf(alike)}")
  }
}


/** @param step every so many texels are read */
private final class ImageAnswering(app: ProstorApp, image: VulkanImage, mip: Int, layer: Int, area: DisplayArea, step: Int, unit: ImageUnit,
                                   black: Option[Double], white: Option[Double]) extends RemoteAnswering {
  import app.given

  private val scope = new CloseableScope
  private val reading: ImageReading = scope.addOrCloseScope(scope(new ImageReader(app.glsl)).read(image, mip, layer, area.x, area.y, area.width, area.height, step))

  override def poll(): RemoteAnswer | Null = {
    val numbers = reading.ready
    if (numbers == null) null
    else {
      val format = image.info.format
      RemoteAnswer.beside {
        val range = unit.rangeOf(numbers, format, black, white)
        new RemoteContent(textOf(numbers, range), ArraySeq(new RemotePicture(numbers.width, numbers.height, numbers.painted(unit.shownBy(range, format)))))
      }
    }
  }

  override def close(): Unit = scope.close()

  private def textOf(numbers: ImageNumbers, range: NumberRange): String = {
    val place = s"${image.label}: ${image.shape}${if (mip + layer > 0) s", the mip $mip of the layer $layer" else ""}" +
      (if (step > 1) s", every ${step}th texel across and down: `part` gives them all" else "")
    val channels = for (channel <- 0 until numbers.channels) yield {
      val name = if (numbers.channels == 1) "" else s"${"rgba"(channel)}: "
      s"$name${unit.textOf(numbers, channel)}"
    }
    val first = numbers.firstBroken
    val broken = if (first == null) "no infinity and no nan" else {
      val count = numbers.width * numbers.height - numbers.spread(0).count
      s"**${NodeText.counted(count, "texel")} with an infinity or nan**, the first at ${area.x + first.x * step}, ${area.y + first.y * step}; shown magenta"
    }
    s"$place\n${channels.mkString("\n")}\n$broken\nblack is ${NodeText.number(range.black)} and white ${NodeText.number(range.white)}${unit.name}"
  }
}
