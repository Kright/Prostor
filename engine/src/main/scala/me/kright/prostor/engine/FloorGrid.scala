package me.kright.prostor.engine

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.*
import me.kright.prostor.glsl.CoveringProgram
import me.kright.prostor.tone.Screen
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq

/** Lines on the floor of the world at each metre, ten and a hundred, with the axes x and z in their colours: what a program shows of itself while something is built or measured.
 * They go over what the windows show, after the tone, so by night and at noon they are alike. What stands on the floor hides them; what is no thicker than a carpet, and glass and smoke, do not.
 *
 * @param beginWork beside the frames */
final class FloorGrid private[engine](compiler: ShaderCompiler, beginWork: (() => Unit) => Unit)(using VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val passes = new WindowPasses("floor_grid")
  private var isBegun = false
  @volatile private var program: CoveringProgram | Null = null
  private var isSeen = false
  /** of the groups of the last viewpoint; made again only for another one */
  private var floors = ArraySeq.empty[FloorView | Null]
  private var floorsOf: Viewpoint | Null = null
  private var floorsAt = 0.0

  /** The first time it takes a moment, in which its shader is made beside the frames. */
  var isShown: Boolean = false

  /** y of the floor */
  var height: Double = 0

  /** 0 to 1 */
  var opacity: Double = 1

  /** whether `app.savePng`, F12 and the `picture` of `prostor-remote` have it too */
  var isInPictures: Boolean = false

  /** whether the windows show it and their pictures are not to */
  private[engine] def isOnlySeen: Boolean = isSeen && !isInPictures

  /** between two frames */
  private[engine] def update(): Unit = if (isShown && !isBegun) {
    isBegun = true
    beginWork { () =>
      val made = scope.addOrCloseScope(new CoveringProgram("floor_grid", FloorGridGlsl.fragment, compiler,
        VulkanPipelineState(depthCompare = VulkanCompare.Always, depthWrite = false, blend = VulkanBlend.Premultiplied)))
      WindowView.targets.foreach(made.prepare)
      program = made
    }
  }

  /** after all that draws into `picture`
   *
   * @param viewpoint without a border
   * @param isFree    whether nothing else is painted over the windows that it would spoil */
  private[engine] def begin(list: VulkanCommandList, picture: HdrPicture, viewpoint: Viewpoint, isFree: Boolean): Unit = {
    isSeen = isShown && isFree && program != null
    if (isSeen) {
      picture.resolveDepth(list)
      if (!(viewpoint eq floorsOf) || floorsAt != height) {
        floors = viewpoint.groups.map(FloorView(_, height))
        floorsOf = viewpoint
        floorsAt = height
      }
    }
  }

  /** Nothing without a [[begin]] that has found it shown.
   *
   * @param shown encoded for `screen` already
   * @param area  of the window in the picture, `scale` texels of it for one of `shown` */
  private[engine] def paint(list: VulkanCommandList, picture: HdrPicture, shown: VulkanImage, window: Int, area: DisplayArea, scale: Double,
                            screen: Screen = Screen.neutral): Unit = if (isSeen) {
    val pass = passes.into(shown, window)
    val depth = picture.resolvedDepth.whole.textureArray
    var i = 0
    while (i < floors.length) {
      val (floor, group) = (floors(i), floorsOf.nn.groups(i))
      val left = Math.max(FloorGrid.pixel(group.x - area.x, scale), 0)
      val top = Math.max(FloorGrid.pixel(group.y - area.y, scale), 0)
      val right = Math.min(FloorGrid.pixel(group.x + group.width - area.x, scale), pass.width)
      val bottom = Math.min(FloorGrid.pixel(group.y + group.height - area.y, scale), pass.height)
      if (right > left && bottom > top && floor != null) {
        list.render(pass, left, top, right - left, bottom - top) { render =>
          program.nn.draw(render)(FloorGridPush(floor, area.x, area.y, scale.toFloat, depth, screen.signal.ordinal, screen.paperLight.toFloat, opacity.toFloat,
            wide = Math.max(1.0, pass.height / 1080.0).toFloat))
        }
      }
      i += 1
    }
  }

  override def close(): Unit = scope.close()
}


private object FloorGrid {
  /** two displays side by side have one edge */
  private def pixel(texels: Int, scale: Double): Int = Math.round(texels / scale).toInt
}
