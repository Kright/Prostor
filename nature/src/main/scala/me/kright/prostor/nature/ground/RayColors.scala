package me.kright.prostor.nature.ground

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.gametools.util.CloseableScope
import me.kright.prostor.glsl.{CoveringProgram, GlslPiece}
import me.kright.prostor.model.LinearColor
import me.kright.prostor.nature.{GroundPaint, GroundView, NatureGlsl}
import me.kright.prostor.scene.{MaterialRow, SceneGlsl, ScenePush}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.*

import java.lang.foreign.{MemorySegment, ValueLayout}
import scala.collection.immutable.ArraySeq

/** The colours of [[RayGrid]]s by the shader of the ground: a picture with one pixel for a corner, read back. */
private[nature] final class RayColors(compiler: ShaderCompiler)(using device: VulkanDevice) extends AutoCloseable {
  import RayColors.*

  private val scope = new CloseableScope
  private val program = scope.addOrCloseScope(new CoveringProgram("ray_colors", fragment, compiler, VulkanPipelineState(depthCompare = VulkanCompare.Always, depthWrite = false)))
  private val picture = scope.addOrCloseScope(new VulkanImage(VulkanImageInfo("ground/ray colors", VulkanFormat.Rgba16Float, side, side * RayGrid.count, target = true)))
  private val readback = scope.addOrCloseScope(new VulkanReadback("ground/ray colors", picture.whole.bytes))
  private val pass = new VulkanRenderPass("ray colors", ArraySeq(VulkanAttachment(picture.whole, VulkanLoad.Discard)))
  private val repeating = device.samplers(VulkanSamplerInfo(anisotropy = 16f))
  program.prepare(pass.targets)

  /** Of those that are moving; the others lose theirs. On any thread: to record it takes 0.4 ms, to submit it 0.1.
   *
   * @param paint of the drawn ground
   * @param viewOf of a grid: with the window alone that it is to read */
  def record(moving: Array[Boolean], columns: Array[Int], rows: Array[Int], paint: GroundPaint, viewOf: Int => GroundView): VulkanCommandList =
    device.queue.record("ground/ray colors") { list =>
      for (number <- moving.indices if moving(number)) {
        val cell = 1 << number
        val ofTile = list.write(paint.copy(view = list.write(viewOf(number))))
        val tile = list.write(RayTile(plain, ofTile, columns(number) * cell, rows(number) * cell, cell.toFloat, (number * side).toFloat)).bits
        list.render(pass, 0, number * side, side, side) { render =>
          program.draw(render)(ScenePush(views = GpuAddress(tile), drawn = GpuAddress(tile), places = GpuAddress(tile), extras = GpuAddress(tile), positions = GpuAddress(tile), surfaces = GpuAddress(tile),
            colors = GpuAddress(tile), materials = GpuAddress(tile), own = GpuUntypedAddress(tile), sky = GpuUntypedAddress(tile), lights = GpuAddress(tile), light = GpuUntypedAddress(tile),
            reflections = GpuUntypedAddress(tile), lightCount = 0, samples = 1, repeating = repeating))
        }
      }
      list.read(picture.whole, readback)
    }

  /** of the last that was submitted, for [[color]] and [[sky]]; null while the card is at it */
  def ready: MemorySegment | Null = readback.ready

  def await(): MemorySegment = readback.await()

  override def close(): Unit = scope.close()
}


private[nature] object RayColors {
  /** pixels: an even number, for a shader asks by squares of four how things change */
  private inline val side = RayGrid.corners + 1

  private val plain = {
    val none = Pga3dVector(0, 0, 0)
    val noMap: GpuTexture = GpuHandle(0)
    MaterialRow(none, 1, none, 0, noMap, 0, 0, 0, LinearColor.white, 0, LinearColor.black, 1, noMap, noMap, noMap, 0)
  }

  val fragment: GlslPiece = new GlslPiece("ray_colors", ArraySeq(GpuStruct[RayTile]),
    s"layout(buffer_reference, std430, buffer_reference_align = ${GpuStruct[RayTile].kind.align}) readonly buffer RayTileAt { ${GpuStruct[RayTile].kind.glsl} at; };\n" +
      GlslPiece.resource(NatureGlsl.getClass, "ray_colors.glsl"), SceneGlsl.push, SceneGlsl.surface, NatureGlsl.ground, NatureGlsl.paint)

  def color(of: MemorySegment, number: Int, corner: Int): LinearColor =
    LinearColor(channel(of, number, corner, 0), channel(of, number, corner, 1), channel(of, number, corner, 2))

  /** the share of its light that gets there */
  def sky(of: MemorySegment, number: Int, corner: Int): Double = channel(of, number, corner, 3)

  private def channel(of: MemorySegment, number: Int, corner: Int, channel: Int): Double = {
    val pixel = (number * side + corner / RayGrid.corners) * side + corner % RayGrid.corners
    java.lang.Float.float16ToFloat(of.getAtIndex(ValueLayout.JAVA_SHORT, 4L * pixel + channel))
  }
}
