package me.kright.prostor.view

import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq
import scala.util.Using

/**
 * What the world is drawn into: a texel is cd/m² × [[scale]], as `toFrame` of GLSL writes it. Another size is another picture.
 *
 * @param layers  more than one are drawn at once, one for each eye
 * @param samples     of a pixel; one is drawn straight into [[resolved]]
 * @param colorFormat one of [[HdrPicture.colorFormats]]
 * @param mips        [[resolved]] has room for all of them; who reads it smaller than it is fills them after [[resolve]] */
final class HdrPicture(val label: String, val width: Int, val height: Int, val layers: Int = 1, val samples: Int = 4,
                       val colorFormat: VulkanFormat = VulkanFormat.Rgba16Float, mips: Boolean = false)
                      (using VulkanDevice) extends AutoCloseable {
  if (!HdrPicture.colorFormats.contains(colorFormat)) {
    throw new IllegalArgumentException(s"$label: a picture of $colorFormat, and light is kept in ${HdrPicture.colorFormats.mkString(" or ")}")
  }

  private val scope = new CloseableScope

  /** with one sample a pixel it is labelled as [[resolved]], which is there in any picture */
  val color: VulkanImage = scope.addOrCloseScope(image(if (samples == 1) "resolved" else "color", colorFormat, samples, hasMips = mips && samples == 1))
  /** reversed, 0 is infinitely far */
  val depth: VulkanImage = scope.addOrCloseScope(image("depth", HdrPicture.depthFormat, samples))

  /** what [[resolve]] makes, for all who read; with one sample a pixel it is [[color]] */
  val resolved: VulkanImage = if (samples == 1) color else scope.addOrCloseScope(image("resolved", colorFormat, 1, hasMips = mips))

  /** what passes draw and resolve into */
  private val (colorView, resolvedView) = (firstMip(color), firstMip(resolved))

  /** for [[pixels]]: a view is made once */
  private lazy val resolvedLayers = ArraySeq.tabulate(layers)(layer => resolved.view(mips = 0 to 0, layers = layer to layer))

  /** What [[resolveDepth]] makes, taken from the card by the first who asks; with one sample a pixel it is [[depth]]. It holds the farthest
   * of the samples where the device has [[VulkanFeature.DepthResolveMinMax]], the first one elsewhere. */
  lazy val resolvedDepth: VulkanImage = if (samples == 1) depth else scope(image("resolved_depth", HdrPicture.depthFormat, 1))

  /** whether [[resolvedDepth]] is the farthest of the samples on this device */
  def isFarthestResolved: Boolean = samples == 1 || depth.device.has(VulkanFeature.DepthResolveMinMax)

  private val black = VulkanLoad.Clear(0f, 0f, 0f, 1f)
  private val far = VulkanLoad.ClearDepth(0f)

  /** clears both */
  val cleared: VulkanRenderPass = pass("cleared", black, far)
  /** continues both */
  val kept: VulkanRenderPass = pass("kept", VulkanLoad.Keep, VulkanLoad.Keep)
  /** clears the depth, has no colour */
  val depthOnly: VulkanRenderPass = new VulkanRenderPass(s"$label/depth_only", ArraySeq.empty, VulkanAttachment(depth.whole, far))
  /** the same, and leaves [[resolvedDepth]] of the rectangle: cheaper than [[resolveDepth]] after it */
  lazy val depthOnlyResolved: VulkanRenderPass =
    if (samples == 1) depthOnly else new VulkanRenderPass(s"$label/depth_only", ArraySeq.empty, VulkanAttachment(depth.whole, far, resolve = toResolved))
  /** continues the depth, has no colour */
  val depthKept: VulkanRenderPass = new VulkanRenderPass(s"$label/depth_kept", ArraySeq.empty, VulkanAttachment(depth.whole, VulkanLoad.Keep))
  /** clears the colour, continues the depth */
  val colorOverDepth: VulkanRenderPass = pass("color_over_depth", black, VulkanLoad.Keep)

  /** of the passes that have both; the same for every size */
  def formats: VulkanTargetFormats = kept.targets

  private lazy val averaging = new VulkanRenderPass(s"$label/resolve",
    ArraySeq(VulkanAttachment(colorView, VulkanLoad.Keep, resolve = VulkanResolve.Average(resolvedView))))

  private lazy val depthResolving =
    new VulkanRenderPass(s"$label/resolve_depth", ArraySeq.empty, VulkanAttachment(depth.whole, VulkanLoad.Keep, resolve = toResolved))

  private var currentExposure = Exposure.ofEv100(15)

  /** per cd/m²; that of a sunny day until it is set */
  def exposure: Double = currentExposure

  /** before the first pass of a frame: what is drawn already stays as it was */
  def exposure_=(perNit: Double): Unit = {
    require(perNit > 0 && perNit < Double.PositiveInfinity, s"$label: an exposure of $perNit per cd/m2")
    currentExposure = perNit
  }

  /** what cd/m² are multiplied by */
  def scale: Double = currentExposure * HdrPicture.white

  /** What is drawn by now, for those who read it: after the last pass that draws, and before each that needs the picture so far. */
  def resolve(list: VulkanCommandList): Unit = resolve(list, x = 0, y = 0, width, height)

  /** the same for the depth, for passes that need places */
  def resolveDepth(list: VulkanCommandList): Unit = resolveDepth(list, x = 0, y = 0, width, height)

  /**
   * One pixel as it is now, for tools and tests; it is on its way until the list is done. Whoever asks closes it.
   *
   * @param x     from the left, in a group of `viewpoint`, whose cameras have drawn the picture
   * @param y     from the top
   * @param layer the eye */
  def pixel(list: VulkanCommandList, viewpoint: Viewpoint, x: Int, y: Int, layer: Int = 0): HdrPixel = {
    val group = viewpoint.groups.find(_.contains(x, y)).getOrElse {
      val groups = viewpoint.groups.map(_.rectangle).mkString("; ")
      throw new IllegalArgumentException(s"$label: no group of the viewpoint has the pixel $x, $y: $groups")
    }
    group.requireIn(this)
    require(layer >= 0 && layer < layers, s"$label: the layer $layer of $layers")

    resolve(list, x, y, 1, 1)
    resolveDepth(list, x, y, 1, 1)
    new HdrPixel(list, this, group, x, y, layer)
  }

  /**
   * The light of a rectangle as it is now, for a file or for numbers. No images of it stay, only the memory of its bytes till it is closed.
   *
   * @param x     of its left top corner, in the pixels of the picture, as `y` is
   * @param layer the eye */
  def pixels(list: VulkanCommandList, x: Int, y: Int, width: Int, height: Int, layer: Int = 0): HdrPixels = {
    require(x >= 0 && y >= 0 && width > 0 && height > 0 && x + width <= this.width && y + height <= this.height, s"$label of ${this.width}x${this.height} is asked for ${width}x$height at $x, $y")
    require(layer >= 0 && layer < layers, s"$label: the layer $layer of $layers")

    def imageOf(format: VulkanFormat): VulkanImage = new VulkanImage(VulkanImageInfo(s"$label/pixels/$format", format, width, height, target = true))

    resolve(list, x, y, width, height)
    val readback = new VulkanReadback(s"$label/pixels", width * height * 8L)
    readback.closeOnFailure {
      Using.resource(imageOf(colorFormat)) { cut =>
        val rectangle = new VulkanCopyRectangles
        rectangle.add(fromX = x, fromY = y, toX = 0, toY = 0, width, height)
        list.copy(resolvedLayers(layer), cut.whole, rectangle)
        if (colorFormat == VulkanFormat.Rgba16Float) list.read(cut.whole, readback)
        else Using.resource(imageOf(VulkanFormat.Rgba16Float)) { halves =>
          list.blit(cut.whole, halves.whole, linear = false)
          list.read(halves.whole, readback)
        }
      }
    }
    new HdrPixels(width, height, exposure, nitsOfOne = 1 / scale, readback)
  }

  override def close(): Unit = scope.close()

  /** of a rectangle alone */
  def resolve(list: VulkanCommandList, x: Int, y: Int, width: Int, height: Int): Unit = {
    if (samples > 1) list.render(averaging, x, y, width, height)(_ => ())
  }

  private def resolveDepth(list: VulkanCommandList, x: Int, y: Int, width: Int, height: Int): Unit = {
    if (samples > 1) list.render(depthResolving, x, y, width, height)(_ => ())
  }

  /** for the depth */
  private def toResolved: VulkanResolve = {
    val to = resolvedDepth.whole
    if (isFarthestResolved) VulkanResolve.Min(to) else VulkanResolve.Sample0(to)
  }

  private def firstMip(image: VulkanImage): VulkanImageView = if (image.info.mipLevels == 1) image.whole else image.view(mips = 0 to 0)

  private def image(name: String, format: VulkanFormat, samples: Int, hasMips: Boolean = false): VulkanImage = {
    val arrayLayers = if (layers == 1) 0 else layers
    new VulkanImage(VulkanImageInfo(s"$label/$name", format, width, height, mipLevels = if (hasMips) VulkanImageInfo.fullMipLevels(width, height) else 1,
      layers = arrayLayers, samples = samples, target = true))
  }

  private def pass(name: String, ofColor: VulkanLoad, ofDepth: VulkanLoad): VulkanRenderPass = {
    new VulkanRenderPass(s"$label/$name", ArraySeq(VulkanAttachment(colorView, ofColor)), VulkanAttachment(depth.whole, ofDepth))
  }
}


object HdrPicture {
  /** The first is exact. The second is for weaker machines: half the bytes, steps of 1 to 3 %. */
  val colorFormats: ArraySeq[VulkanFormat] = ArraySeq(VulkanFormat.Rgba16Float, VulkanFormat.B10G11R11Float)
  val depthFormat: VulkanFormat = VulkanFormat.D32Float

  /** What a texel of the white of the screen holds, at any exposure. It leaves room for what is brighter: a texel ends at 65504. */
  inline val white = 1.0 / 64

  /** what a pipeline is made for before there is a picture; `depthOnly` has no colours */
  def formats(samples: Int = 4, layers: Int = 1, colorFormat: VulkanFormat = VulkanFormat.Rgba16Float): VulkanTargetFormats =
    VulkanTargetFormats(ArraySeq(colorFormat), depthFormat, samples, layers)

  /** the numbers of samples `card` draws pictures of `colorFormat` with; empty if it has none */
  def samplesOn(card: VulkanPhysicalDevice, colorFormat: VulkanFormat): ArraySeq[Int] =
    colorFormat.targetSamplesOn(card).intersect(depthFormat.targetSamplesOn(card))

  /** Makes for pictures of `formats` the pipelines of all that has drawn into those of `like`, by their own passes or into `resolved` alone, as mips
   * are, whoever's program it is. On any thread, before the first frame that draws into the other picture. */
  def prepare(formats: VulkanTargetFormats, like: VulkanTargetFormats)(using device: VulkanDevice): Unit = {
    val whole = ArraySeq(like -> formats)
    val kinds = if (Option(like.depth).isEmpty) whole else {
      whole :+ like.copy(colors = ArraySeq.empty) -> formats.copy(colors = ArraySeq.empty) :+ like.copy(depth = null, samples = 1) -> formats.copy(depth = null, samples = 1)
    }
    for (case program: VulkanProgram <- device.lifetimes.live; known <- program.pipelines; (_, next) <- kinds.find(_._1 == known.targets)) {
      prepare(program, known.state, next)
    }
  }

  private def prepare(program: VulkanProgram, state: VulkanPipelineState, formats: VulkanTargetFormats): Unit = {
    try program.pipeline(state, formats) catch {
      case _: IllegalStateException if program.isClosed => ()
    }
  }
}
