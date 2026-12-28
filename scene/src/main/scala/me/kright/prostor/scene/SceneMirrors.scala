package me.kright.prostor.scene

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dRotor
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{HdrPicture, ViewGroup}
import me.kright.prostor.scene.mirror.{MirrorLayout, PlacedGlass, SeenGlass}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuStruct

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.collection.mutable.ArrayBuffer

/** Draws what the mirrors of a [[Scene]] show: a picture for each glass that a display sees, all in one image, by the versions, the lights and the changes of
 * the selection it is given. */
final class SceneMirrors private[scene](scene: => Scene, compiler: ShaderCompiler)(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val glasses = scope.addOrCloseScope(new VulkanBuffer[SeenGlass]("scene/mirrors", 2 * SceneMirrors.most + 1))
  private val written = scope(Arena.ofShared().nn).allocate(glasses.count.toLong * glasses.elementBytes, 16).nn
  private val smooth = device.samplers(VulkanSamplerInfo(filter = VulkanFilter.Linear, wrapU = VulkanWrap.ClampToEdge, wrapV = VulkanWrap.ClampToEdge))
  /** for [[SceneModel.parameters]] */
  val materialType: MaterialType[MirrorParameters] = MirrorMaterial.typeOver(glasses.address)
  private var image: VulkanImage | Null = null
  /** for water */
  val level: LevelMirror = scope.addOrCloseScope(new LevelMirror(scene, compiler))
  private val layout = new MirrorLayout
  private val rectangles = new VulkanCopyRectangles
  // who draws a mirror without `draw` reads it too
  device.uploads.writeBytes(glasses.slice(0, glasses.count))(_.fill(0))

  /** Pixels of a picture for one that its glass has on the display: at 1 edges keep 0.88 of what they have without a mirror, at 1.25 0.95, at 1.4 0.98. */
  var scale: Double = 1.25
  /** Pixels of the longer side of a picture: where `scale` asks for more, the picture is as much coarser. So the largest glass gives up its pixels first. */
  var longestSide: Int = Int.MaxValue
  /** Where a selection has no [[SceneSelection.reflections]]; where it has them, [[choice]] says which glass is too small for a picture. */
  var fade: MirrorFade = MirrorFade.none
  var isOn: Boolean = true
  /** where a selection has [[SceneSelection.reflections]] */
  var choice: MirrorChoice = MirrorsByPixels()
  /** of the last [[draw]] */
  private var hasReflections = false

  /** What a mirror reflects goes as if its glass were turned about its middle; the mesh stays, for one that fills its housing has no room to turn. All mirrors at `node` and below it, from the next
   * [[Scene.select]] on; a driver may do it in each frame.
   *
   * @param turn      in the space of `node`, null for a glass that looks where its mesh does
   * @param clearance metres before the glass, as it is and as it would be turned, that it does not show: the rim of the housing is there */
  def turn(node: SceneNode, turn: Pga3dRotor | Null, clearance: Double = 0.03): Unit = scene.aimMirrors(node, if (turn == null) null else MirrorAim(turn, clearance))

  /** of the last [[draw]] */
  def views: collection.IndexedSeq[MirrorView] = layout.views

  /** After [[Scene.select]], before the displays, whose picture it borrows: what was in it is lost. If no display sees a glass, it does nothing.
   *
   * @param picture its exposure is set
   * @param passes  of the program into each mirror, between what is opaque and what is blended */
  def draw(list: VulkanCommandList, seen: SceneSelection, picture: HdrPicture, light: FrameLight = PlainLighting)
          (passes: SceneDraws => Unit = _ => ()): Unit = {
    level.draw(list, seen, picture, light)(passes)
    hasReflections = seen.isTraced
    val groups = placed(layout, seen, picture, isFrame = true)
    if (groups.isEmpty) {
      if (seen.mirrors.nonEmpty) write(list, groups, seen, picture)
      return
    }

    list.scope("mirrors") {
      val draws = scene.prepass(list, seen, picture, groups, ViewKind.Mirror)
      scene.opaque(list, draws, light)
      passes(draws)
      scene.blended(list, draws, light)

      picture.resolve(list, 0, 0, layout.width, layout.height)
      rectangles.clear()
      for (i <- FastRange(groups.length)) {
        val group = groups(i)
        rectangles.add(group.x, group.y, group.x, group.y, group.width, group.height)
      }
      list.copy(picture.resolved.whole, imageFor(layout.width, layout.height, picture).whole, rectangles)
      list.render(picture.cleared, 0, 0, layout.width, layout.height)(_ => ())
    }
    write(list, groups, seen, picture)
  }

  /** what a [[draw]] of `seen` would draw, a group for each of `layout.views`
   *
   * @param isFrame whether the next frame is to know what was chosen */
  private[scene] def placed(layout: MirrorLayout, seen: SceneSelection, picture: HdrPicture, isFrame: Boolean): ArraySeq[ViewGroup] =
    layout.place(if (isOn) seen.mirrors else SceneMirrors.none, seen.viewpoint.groups, scale, longestSide, if (hasReflections) MirrorFade.none else fade,
      if (hasReflections) choice else MirrorsByCamera, isFrame, picture)

  override def close(): Unit = {
    val last = image
    if (last != null) last.close()
    scope.close()
  }

  private def write(list: VulkanCommandList, groups: ArraySeq[ViewGroup], seen: SceneSelection, picture: HdrPicture): Unit = {
    val bytes = glasses.elementBytes.toLong
    val count = groups.length + layout.aimed.length
    written.asSlice(count * bytes, bytes).nn.fill(0)
    for (i <- FastRange(groups.length)) {
      GpuStruct.write[SeenGlass](SeenGlass(layout.views(i), groups(i), seen.viewpoint.origin, picture.scale, image.nn.whole.texture, smooth), written, i * bytes)
    }
    for (i <- FastRange(layout.aimed.length)) {
      GpuStruct.write[SeenGlass](SeenGlass.withoutPicture(layout.aimed(i), seen.viewpoint.origin), written, (groups.length + i) * bytes)
    }
    list.copy(written.asSlice(0, (count + 1) * bytes).nn, glasses, first = 0)
  }

  private def imageFor(width: Int, height: Int, picture: HdrPicture): VulkanImage = {
    val before = image
    val format = picture.colorFormat
    if (before != null && before.info.format == format && before.info.width >= width && before.info.height >= height) before
    else {
      def rounded(size: Int, last: Int): Int = Math.max((size + 255) / 256 * 256, last)
      val (lastWidth, lastHeight) = if (before == null) (0, 0) else (before.info.width, before.info.height)
      val made = new VulkanImage(VulkanImageInfo("scene/mirrors", format, rounded(width, lastWidth), rounded(height, lastHeight)))
      image = made
      if (before != null) before.close()
      made
    }
  }
}


object SceneMirrors {
  /** glasses with a picture in a frame, for as many displays go into one culling; of more the highest */
  inline val most = SceneDraws.mostLists
  private val none = ArrayBuffer.empty[PlacedGlass]
}
