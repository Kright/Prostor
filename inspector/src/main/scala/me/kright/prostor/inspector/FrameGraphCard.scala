package me.kright.prostor.inspector

import me.kright.prostor.vulkan.{VulkanImage, VulkanRecord, VulkanRowKind, sizeText}

import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** What is drawn as one node of [[FrameGraphLayout]]: a pass, a folded group of them, an image or a buffer as a pass has left it, or many of them
 * gathered. Places are in heights of a letter.
 *
 * @param name   the same in the next layout
 * @param passes of one it is a pass, of several a group; none for images and buffers
 * @param states what it stands for when it has no passes */
private[inspector] final class FrameGraphCard(val name: String, val title: String, val column: Int, val group: String,
                                              val passes: ArraySeq[FrameGraphPass], val states: ArraySeq[FrameGraphState]) {
  var x, y, height = 0f
  /** what the passes read, one for each card it lies on */
  val ports = ArrayBuffer[FrameGraphPort]()

  /** null for all but one image that passes draw or compute */
  val picture: FrameGraphState | Null = if (states.length == 1 && states(0).resource.isDrawn) states(0) else null

  /** of the picture, which is as wide as the card or as high as [[FrameGraphCard.mostPicture]] */
  val (pictureWidth, pictureHeight) = {
    val view = if (picture == null) null else picture.view
    if (view == null) (0f, 0f)
    else {
      val room = FrameGraphCard.width - 2 * FrameGraphCard.margin
      val height = Math.min(room * view.height / view.width, FrameGraphCard.mostPicture)
      (Math.min(height * view.width / view.height, room), Math.max(height, 0.3f))
    }
  }

  def isGroup: Boolean = passes.length > 1

  def share: Double = passes.iterator.map(_.share).sum

  val gpuNs: Long = passes.iterator.map(_.gpuNs).foldLeft(0L)(VulkanRecord.sum)
  val cpuNs: Long = passes.iterator.map(_.cpuNs).foldLeft(0L)(VulkanRecord.sum)

  /** under the title */
  val lines: ArraySeq[String] =
    if (passes.nonEmpty) FrameGraphCard.linesOf(this)
    else if (states.length == 1) FrameGraphCard.linesOf(states(0).resource)
    else ArraySeq(FrameGraphCard.countOf(states), sizeText(states.iterator.map(_.resource.bytes).sum))
}


private[inspector] object FrameGraphCard {
  inline val width = 15f
  inline val margin = 0.4f
  inline val titleHeight = 1.5f
  inline val lineHeight = 1.15f
  inline val mostPicture = 11f

  def countOf(states: ArraySeq[FrameGraphState]): String = {
    val images = states.count(_.resource.image != null)
    val buffers = states.length - images
    if (images == 0) s"$buffers buffers" else if (buffers == 0) s"$images images" else s"$images images, $buffers buffers"
  }

  private def linesOf(card: FrameGraphCard): ArraySeq[String] = {
    val share = if (card.gpuNs < 0) "" else s"  ${NumberText.of(card.share * 100, digits = 1)} %"
    ArraySeq(s"GPU ${NumberText.ms(card.gpuNs)}$share", s"CPU ${NumberText.ms(card.cpuNs)}", doneBy(card.passes))
  }

  private def doneBy(passes: ArraySeq[FrameGraphPass]): String = {
    def sum(of: FrameGraphPass => Long): Long = passes.iterator.map(of).foldLeft(0L)(VulkanRecord.sum)
    val (draws, triangles, dispatches, bytes) = (sum(_.draws), sum(_.triangles), sum(_.dispatches), sum(_.bytes))
    val words = ArrayBuffer[String]()
    if (passes.length > 1) words += s"${passes.length} passes"
    if (draws > 0) words += s"${NumberText.counted(draws, "draw", "draws")}, ${if (triangles < 0) "by the GPU" else s"${count(triangles)} tri"}"
    if (dispatches > 0) words += NumberText.counted(dispatches, "dispatch", "dispatches")
    if (bytes > 0) words += sizeText(bytes)
    if (words.isEmpty) kindOf(passes(0)) else words.mkString(", ")
  }

  private def kindOf(pass: FrameGraphPass): String = pass.kind match {
    case VulkanRowKind.Render => "no draws"
    case VulkanRowKind.Compute => "no dispatches"
    case VulkanRowKind.Build => "structures for rays"
    case VulkanRowKind.Scope => "commands of one's own"
    case _ => "nothing copied"
  }

  private def count(number: Long): String =
    if (number < 10_000) number.toString else if (number < 10_000_000) s"${number / 1000}k" else s"${number / 1_000_000}M"

  private def linesOf(resource: FrameGraphResource): ArraySeq[String] = {
    val image = resource.image
    val bytes = if (resource.bytes == 0) "not ours" else sizeText(resource.bytes)
    if (image == null) ArraySeq(bytes)
    else ArraySeq(sizeOf(image), Seq(partsOf(image), bytes).filter(_.nonEmpty).mkString(", "))
  }

  private def sizeOf(image: VulkanImage): String = s"${image.info.width}x${image.info.height} ${image.info.format}"

  private def partsOf(image: VulkanImage): String = Seq(
    if (image.info.samples > 1) s"${image.info.samples} samples" else "",
    if (image.arrayLayers > 1) s"${image.arrayLayers} layers" else "",
    if (image.info.mipLevels > 1) s"${image.info.mipLevels} mips" else "").filter(_.nonEmpty).mkString(", ")
}
