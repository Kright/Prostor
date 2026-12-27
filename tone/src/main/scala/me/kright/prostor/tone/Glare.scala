package me.kright.prostor.tone

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{EyeField, EyeScreen, HdrPicture, Viewpoint}
import me.kright.prostor.glsl.{CoveringProgram, GlslPiece}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuSampler}

import scala.collection.immutable.ArraySeq

/**
 * The light an eye scatters inside itself. What a screen can show the eye before it scatters by itself; so only what is over the peak of the
 * screen a lamp is on goes, by [[EyeGlare]], from its pixel into the halo. It is laid by angles, not by pixels: the same on all displays of a
 * viewpoint and at any resolution. One for a viewer, for it keeps images as large as a third of the picture. On the thread of the frame.
 *
 * @param eye set between frames too: then the next [[draw]] counts its tables, and nothing on the GPU is made anew */
final class Glare(compiler: ShaderCompiler, var eye: EyeGlare = EyeGlare())(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val gathered = program(ToneGlsl.glareGathered)
  private val narrowed = program(ToneGlsl.glareNarrowed)
  private val widened = program(ToneGlsl.glareWidened, VulkanPipelineState(blend = VulkanBlend.Add))
  private val linear = Glare.sampler(device)

  private var currentStrength = 1.0

  private var levels: GlareLevels | Null = null
  private var spread: GlareSpread | Null = null
  /** the displays of `spread` with the limits of `limitedBy` */
  private var limited: ArraySeq[EyeScreen] = ArraySeq.empty
  private var limitedBy: ArraySeq[Screen] = ArraySeq.empty
  /** an image, for a picture may get another one */
  private var drawnFrom: VulkanImage | Null = null

  /** What the halo is multiplied by: 1 as in the eye, 0 for no glare. Above 1 a lamp gives more of what its screen cannot show, and when nothing
   * is left of that, the halo still grows, by light out of nothing. */
  def strength: Double = currentStrength

  /** between frames, at no cost */
  def strength_=(ofEye: Double): Unit = {
    require(ofEye >= 0 && ofEye <= Glare.strongest, s"the strength of a glare is from 0 to ${Glare.strongest}, not $ofEye")
    currentStrength = ofEye
  }

  /** After `picture.resolve`, before the tone.
   *
   * @param screens one for each group of the viewpoint, or one for all */
  def draw(list: VulkanCommandList, viewpoint: Viewpoint, picture: HdrPicture, screens: ArraySeq[Screen] = Screen.allNeutral): Unit = {
    drawnFrom = null
    if (strength == 0) return

    val levels = levelsFor(picture)
    val spread = spreadFor(viewpoint, levels)
    if (limitedBy != screens) {
      limited = displaysLike(screens, spread.field)
      limitedBy = screens
    }
    drawnFrom = picture.resolved
    val count = levels.images.length

    list.render(levels.filled(0)) { render =>
      gathered.draw(render)(GlareGatheredPush(list.write(displays.length)(i => displays(i)), displays.length, picture.resolved.whole.textureArray,
        spread.middleX, spread.middleY, spread.texel.toFloat, levels.images(0).info.width, levels.images(0).info.height, nitsOfWhite = (1 / picture.exposure).toFloat))
    }
    var i = 1
    while (i < count) {
      level(list, narrowed, levels.images(i - 1), levels.filled(i), strength = 1f)
      i += 1
    }
    i = count - 2
    while (i >= 0) {
      level(list, widened, levels.images(i + 1), levels.added(i), (spread.shares(i + 1) / spread.shares(i)).toFloat)
      i -= 1
    }
  }

  private def displaysLike(screens: ArraySeq[Screen], field: EyeField): ArraySeq[EyeScreen] = {
    val groups = field.viewpoint.groups
    require(screens.length == 1 || screens.length == groups.length, s"a viewpoint of ${groups.length} displays is given ${screens.length} screens")
    val headrooms = groups.indices.flatMap(i => groups(i).cameras.map(_ => screens(if (screens.length == 1) 0 else i).headroom))
    field.screens.zip(headrooms).map((screen, headroom) => screen.copy(limit = (headroom * HdrPicture.white).toFloat))
  }

  /** those of the last [[draw]], with what their screens can show */
  def displays: ArraySeq[EyeScreen] = limited

  /** how the halo of `picture` is read, by lists after the one that draws it too */
  def write(list: VulkanCommandList, picture: HdrPicture): GpuAddress[GlareData] = {
    if (drawnFrom ne picture.resolved) throw new IllegalStateException(s"${picture.label} is shown and its glare is not drawn: tone.prepare goes before meter.measure and tone.draw")
    val spread = this.spread.nn
    list.write(GlareData(levels.nn.images(0).whole.textureArray, linear, list.write(displays.length)(i => displays(i)), displays.length, spread.middleX, spread.middleY, spread.texel.toFloat,
      strength = (spread.shares(0) * strength).toFloat, moved = Math.min(spread.moved * strength, 1.0).toFloat))
  }

  override def close(): Unit = {
    val last = levels
    if (last != null) last.close()
    scope.close()
  }

  private def level(list: VulkanCommandList, program: CoveringProgram, from: VulkanImage, into: VulkanRenderPass, strength: Float): Unit = {
    list.render(into)(render => program.draw(render)(GlareLevelPush(from.whole.textureArray, linear, strength)))
  }

  private def levelsFor(picture: HdrPicture): GlareLevels = {
    val before = levels
    if (before != null && before.pictureWidth == picture.width && before.pictureHeight == picture.height && before.layers == picture.layers) before
    else {
      val made = new GlareLevels(picture.width, picture.height, picture.layers)
      if (before != null) before.close()
      levels = made
      spread = null
      made
    }
  }

  private def spreadFor(viewpoint: Viewpoint, levels: GlareLevels): GlareSpread = {
    val before = spread
    if (before != null && before.eye == eye && before.field.holdsFor(viewpoint)) before
    else {
      val made = new GlareSpread(viewpoint, levels, eye)
      spread = made
      limitedBy = ArraySeq.empty
      made
    }
  }

  private def program(fragment: GlslPiece, state: VulkanPipelineState = VulkanPipelineState()): CoveringProgram =
    scope.addOrCloseScope(new CoveringProgram(fragment.name, fragment, compiler, state))
}


object Glare {
  /** at 30 a street at dusk is dark behind its own halos already */
  inline val strongest = 100.0

  /** black outside */
  private[tone] def sampler(device: VulkanDevice): GpuSampler =
    device.samplers(VulkanSamplerInfo(VulkanFilter.Linear, VulkanWrap.ClampToBorder, VulkanWrap.ClampToBorder))
}
