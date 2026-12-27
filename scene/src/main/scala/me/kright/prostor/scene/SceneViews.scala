package me.kright.prostor.scene

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.scene.pipeline.{SceneDrawer, ScenePipelines}
import me.kright.prostor.scene.question.{SceneViewData, ViewedDraws, ViewNumbers, ViewPainter, ViewPlace}
import me.kright.prostor.view.HdrPicture
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuUntypedAddress

import scala.collection.immutable.ArraySeq

/** Pictures of numbers in place of light, for who looks for what is dear or wrong in a [[Scene]]. [[draw]] after its light, [[paint]] over what is shown. */
final class SceneViews private[scene](compiler: ShaderCompiler, pipelines: ScenePipelines, drawer: SceneDrawer, lighting: SceneLighting, reflections: SceneReflections)(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  @volatile private var painter: ViewPainter | Null = null
  private var into: ViewNumbers | Null = null
  /** what is in [[into]] */
  private var drawn: SceneView = SceneView.Overdraw

  /** What the last [[draw]] has left, one for each pixel of its picture, as `view.frag` tells; null for nothing. */
  def numbers: VulkanImage | Null = {
    val made = into
    if (made == null) null else made.resolved
  }

  /** why this scene cannot be seen so on this device; null if it can */
  def refusal(view: SceneView): String | Null = view match {
    case SceneView.Triangles if !device.has(VulkanFeature.Barycentrics) => s"${device.physical}: no `${VulkanFeature.Barycentrics.vulkanName}`"
    case SceneView.SunMaps | SceneView.Lamps if lighting.viewGlsl == null => "the `lighting` of the scene has no `viewGlsl`"
    case SceneView.Rays | SceneView.RayLight if !reflections.sendsRays => "the `reflections` of the scene send no rays: an app has them by `hasRays = true`"
    case SceneView.Rays | SceneView.RayLight if !reflections.isPossible(device) => s"${device.physical} has no rays for the `reflections` of the scene"
    case _ => null
  }

  /** Makes the pipelines of all views, for all that the scene has met by now and will meet later: on any thread, a second and more the first time.
   *
   * @param shown of the passes that [[paint]] will draw in */
  def prepare(shown: ArraySeq[VulkanTargetFormats]): Unit = {
    pipelines.prepareViews()
    synchronized {
      val made = if (painter == null) scope(new ViewPainter(compiler)) else painter.nn
      shown.foreach(made.prepare)
      painter = made
    }
  }

  /** whether [[prepare]] has ended once */
  def isReady: Boolean = painter != null

  /** The numbers of what `draws` show, over the depth that is there: after the passes that draw into it. */
  def draw(list: VulkanCommandList, draws: SceneDraws, view: SceneView, light: FrameLight = PlainLighting): Unit = {
    if (!isReady) throw new IllegalStateException(s"$view of a scene is drawn and not prepared: `prepare` of its views comes before")
    draws.requireOf(list)
    val why = refusal(view)
    if (why != null) throw new IllegalArgumentException(s"$view of a scene: $why")
    drawer.requireOurs(light)
    light.requireFor(draws.selection.viewpoint)
    val numbers = numbersFor(draws.picture)
    drawn = view
    if (draws.selection.objectCount == 0) list.render(numbers.pass)(_ => ())
    else {
      val buffers = draws.selection.buffers
      val seen = draws.selection
      val data = list.write(SceneViewData(
        chosen = seen.chosen.buffer.address,
        versions = buffers.versions.address,
        lods = buffers.lods.address,
        reflections = if (seen.isTraced) seen.reflections else GpuUntypedAddress(buffers.versions.address.bits),
        view = view.ordinal,
        isTraced = if (seen.isTraced) 1 else 0,
        hasLods = if (seen.hasLods) 1 else 0))
      drawer.numbers(list, draws, light, new ViewedDraws(numbers.pass, GpuUntypedAddress(data.bits), pipelines.materials.viewed(_, draws.formats, _, view)))
    }
  }

  /** The numbers of the last [[draw]] in the colours of its view, over the whole of a pass.
   *
   * @param x       of the left edge of the pass in the picture of the draws, `y` of its top one
   * @param scale   texels of that picture for one of the pass
   * @param signal  what the image holds
   * @param paper   how bright white is there, `Screen.paperLight`
   * @param opacity less than 1 leaves some of what is there */
  def paint(list: VulkanCommandList, pass: VulkanRenderPass, x: Int = 0, y: Int = 0, scale: Double = 1, signal: VulkanSignal = VulkanSignal.Srgb8, paper: Double = 1,
            opacity: Double = 1): Unit = {
    val (painter, numbers) = (this.painter, this.numbers)
    if (painter == null || numbers == null) throw new IllegalStateException("numbers of a scene are painted and not drawn")
    signal.requireIn(pass.targets, "a view of a scene")
    painter.paint(list, pass, numbers.whole.textureArray, drawn, ViewPlace(x, y, scale.toFloat, opacity.toFloat, signal.ordinal, paper.toFloat))
  }

  /** gives the memory of the numbers back, until the next [[draw]] */
  def rest(): Unit = {
    val made = into
    into = null
    if (made != null) made.close()
  }

  override def close(): Unit = {
    rest()
    scope.close()
  }

  private def numbersFor(picture: HdrPicture): ViewNumbers = {
    val known = into
    if (known != null && known.isOver(picture)) known
    else {
      rest()
      val made = new ViewNumbers(picture)
      into = made
      made
    }
  }
}


object SceneViews {
  /** exact for whole numbers, and with an alpha */
  private[scene] val format: VulkanFormat = VulkanFormat.Rgba16Float

  private[scene] def formatsOver(picture: VulkanTargetFormats): VulkanTargetFormats = picture.copy(colors = ArraySeq(format))
}
