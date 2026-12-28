package me.kright.prostor.scene

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.geom.Pga3dViewWindow
import me.kright.gametools.pga3d.{Pga3dPlane, Pga3dPoint, Pga3dVector}
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.scene.mirror.{LevelPush, LevelView}
import me.kright.prostor.view.{Camera, HdrPicture, ViewGlsl, ViewGroup}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.{GpuAddress, GpuHandle, GpuStruct, IVec2}

import scala.collection.immutable.ArraySeq

/** A mirror without edges that lies level: water, a wet floor. What stands over it is drawn once more for each display, as an eye under the level sees it, and a material of the program takes from
 * there what its own waves show: `levelMirrored` of [[LevelMirror.glsl]]. Nothing is made before it is on. */
final class LevelMirror private[scene](scene: => Scene, compiler: ShaderCompiler)(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  private val rows = scope.addOrCloseScope(new VulkanBuffer[LevelView]("scene/level", LevelMirror.most + 1))
  private lazy val program = scope(compiler.computeProgram("scene/level", LevelMirror.shader))
  private val smooth = device.samplers(VulkanSamplerInfo(wrapU = VulkanWrap.ClampToEdge, wrapV = VulkanWrap.ClampToEdge, anisotropy = 16f))
  private var seen, depth: VulkanImage | Null = null
  private var mips = Array.empty[VulkanImageView]
  private var isWritten = false
  device.uploads.writeBytes(rows.slice(0, rows.count))(_.fill(0))

  /** in the world, metres; NaN for none */
  var height: Double = Double.NaN
  /** pixels of its picture for one of the display, each way */
  var scale: Double = 0.5

  /** for the parameters of a material: as long as the scene is there */
  def address: GpuAddress[LevelView] = rows.address

  private[scene] def draw(list: VulkanCommandList, selection: SceneSelection, picture: HdrPicture, light: FrameLight)(passes: SceneDraws => Unit): Unit = {
    val displays = selection.viewpoint.groups
    val isSeen = !height.isNaN && displays.length <= LevelMirror.most && displays.forall(group => group.cameras.size == 1 && group.cameras(0).eye.y > height)
    if (!isSeen) {
      if (isWritten) list.copyTaken(list.write(LevelMirror.nothing).bits, rows, first = 0)
      isWritten = false
      return
    }

    val groups = displays.map(under)
    var width, tall = 0
    for (i <- FastRange(groups.length)) {
      width = Math.max(width, groups(i).x + groups(i).width)
      tall = Math.max(tall, groups(i).y + groups(i).height)
    }
    list.scope("level mirror") {
      val draws = scene.prepass(list, selection, picture, groups, ViewKind.Mirror)
      scene.opaque(list, draws, light)
      passes(draws)
      scene.blended(list, draws, light)
      picture.resolve(list, 0, 0, width, tall)
      picture.resolveDepth(list)
      val (color, far) = imagesFor(width, tall)
      list.writes(mips(0)).writes(far.whole)
      list.compute("level mirror") { compute =>
        compute.bind(program)
        for (i <- FastRange(groups.length)) {
          val group = groups(i)
          compute.push(LevelPush(draws.views(i), IVec2(group.x, group.y), IVec2(group.width, group.height), (height - selection.viewpoint.origin.y).toFloat,
            picture.resolved.whole.texture, picture.resolvedDepth.whole.texture, mips(0).storage, far.whole.storage))
          compute.dispatch(Math.ceilDiv(group.width, 8), Math.ceilDiv(group.height, 8), 1)
        }
      }
      FastRange.cfor(1, _ < mips.length, _ + 1)(i => list.blit(mips(i - 1), mips(i)))
      list.render(picture.cleared, 0, 0, width, tall)(_ => ())
      val written = list.write(groups.length + 1) { i =>
        if (i == groups.length) LevelMirror.nothing
        else LevelView(displays(i).cameras(0).eye, groups(i), selection.viewpoint.origin, picture.scale, color.whole.texture, far.whole.texture, width, tall, smooth)
      }
      list.copyTaken(written.bits, rows, first = 0)
    }
    isWritten = true
  }

  override def close(): Unit = {
    if (seen != null) seen.nn.close()
    if (depth != null) depth.nn.close()
    scope.close()
  }

  /** what an eye of `group` sees in a still mirror, from the other side: right and left change places */
  private def under(group: ViewGroup): ViewGroup = {
    val camera = group.cameras(0)
    val window = camera.window
    val (forward, up) = (camera.axisForward, camera.axisUp)
    ViewGroup(
      Camera(Pga3dPoint(camera.eye.x, 2 * height - camera.eye.y, camera.eye.z), forward = Pga3dVector(forward.x, -forward.y, forward.z), up = Pga3dVector(up.x, -up.y, up.z),
        window = Pga3dViewWindow(left = -window.right, right = -window.left, bottom = window.bottom, top = window.top), near = camera.near),
      (group.x * scale).toInt, (group.y * scale).toInt, Math.max((group.width * scale).toInt, 1), Math.max((group.height * scale).toInt, 1))
  }

  private def imagesFor(width: Int, height: Int): (VulkanImage, VulkanImage) = {
    val before = seen
    if (before == null || before.info.width != width || before.info.height != height) {
      val old = depth
      val made = new VulkanImage(VulkanImageInfo("scene/level", VulkanFormat.Rgba16Float, width, height, mipLevels = Math.min(VulkanImageInfo.fullMipLevels(width, height), 6), storage = true))
      seen = made
      depth = new VulkanImage(VulkanImageInfo("scene/level/depth", VulkanFormat.R32Float, width, height, storage = true))
      mips = Array.tabulate(made.info.mipLevels)(i => made.view(mips = i to i))
      if (before != null) before.close()
      if (old != null) old.close()
    }
    (seen.nn, depth.nn)
  }
}


object LevelMirror {
  /** displays with a picture */
  inline val most = SceneDraws.mostLists
  private val nowhere = Pga3dPlane(0, 0, 0, 0)
  private val nothing = LevelView(Pga3dVector.zero, 0, nowhere, nowhere, nowhere, 0, 0, 0, 0, 0, GpuHandle(0), GpuHandle(0), GpuHandle(0))

  /** `levelMirrored`, for the `uses` of a [[MaterialType]] */
  val glsl: GlslPiece = new GlslPiece("level_mirror", ArraySeq(GpuStruct[LevelView]),
    s"const int mostLevelViews = $most;\n" + GlslPiece.resource(getClass, "level_mirror.glsl"), ViewGlsl.table)

  private val shader: GlslPiece = new GlslPiece("level_mirror.comp", ArraySeq(GpuStruct[LevelPush]), GlslPiece.resource(getClass, "level_mirror.comp.glsl"), ViewGlsl.table, ViewGlsl.views)
}
