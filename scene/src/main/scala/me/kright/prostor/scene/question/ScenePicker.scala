package me.kright.prostor.scene.question

import me.kright.gametools.util.CloseableScope
import me.kright.prostor.view.{ViewGroup, Viewpoint}
import me.kright.prostor.scene.{CullView, PlainLighting, SceneNode, ScenePick, ViewKind}
import me.kright.prostor.scene.cull.SceneCuller
import me.kright.prostor.scene.gpu.SceneTables
import me.kright.prostor.scene.pipeline.{MaterialPipelines, SceneDrawer}
import me.kright.prostor.vulkan.struct.*
import me.kright.prostor.vulkan.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Draws what is around a pixel, for a [[ScenePick]]. By the thread that changes the scene. */
private[scene] final class ScenePicker(tables: SceneTables, culler: SceneCuller, drawer: SceneDrawer, materials: MaterialPipelines)(using device: VulkanDevice) extends AutoCloseable {
  private val scope = new CloseableScope
  /** those of no pick that is open */
  private val free = mutable.ArrayDeque[PickPicture]()

  def pick(viewpoint: Viewpoint, x: Int, y: Int, without: ArraySeq[SceneNode]): ScenePick = {
    val group = viewpoint.groups.find(_.contains(x, y))
    if (group.isEmpty || tables.objects.slots.end == 0) return ScenePick.empty

    if (free.isEmpty) free += scope(new PickPicture)
    val into = free.last
    val display = group.get
    device.queue.run("scene/pick")(draw(_, viewpoint, PickPicture.around(display, x, y), bitsOf(without), into))
    free.removeLast()
    new ScenePick(new PickAnswer(into, viewpoint.origin, display.cameras(0).eye, tables.objects.placedParts, () => free += into))
  }

  override def close(): Unit = scope.close()

  private def draw(list: VulkanCommandList, viewpoint: Viewpoint, around: ViewGroup, leftOut: Array[Int], into: PickPicture): Unit = {
    val groups = ArraySeq(around)
    // the versions are those of the frame
    val seen = culler.select(list, viewpoint, isFrame = false)
    seen.leaveDark()
    val draws = culler.cull(list, seen, CullView.of(groups, viewpoint.origin, ViewKind.Display), into.picture.samples)
    culler.drawInto(list, draws, into.picture, groups)
    val bits = if (leftOut.isEmpty) GpuAddress[Int](seen.buffers.materials.address.bits) else list.write(leftOut.length)(i => leftOut(i))
    for (layer <- into.layers.indices) {
      for (i <- 0 until layer) list.use(into.layers(i).whole, VulkanImageUse.Sampled)
      val before = if (layer == 0) GpuAddress[PickedLayer](bits.bits) else list.write(layer)(i => PickedLayer(into.layers(i).whole.texture))
      val data = list.write(ScenePickData(bits, before, leftOut.length, layer))
      drawer.numbers(list, draws, PlainLighting, new ViewedDraws(into.passes(layer), GpuUntypedAddress(data.bits), (bucket, _) => materials.picked(bucket)))
    }
    for (layer <- into.layers.indices) list.read(into.layers(layer).whole, into.readbacks(layer))
  }

  /** one for each object at `nodes` and below them, in words, as far as the last of them */
  private def bitsOf(nodes: ArraySeq[SceneNode]): Array[Int] = {
    var words = Array.empty[Int]
    def add(node: SceneNode): Unit = {
      for (part <- node.parts if part.isPlaced) {
        val end = part.firstSlot + node.objectCount
        if (words.length * 32 < end) words = java.util.Arrays.copyOf(words, (end + 31) / 32).nn
        for (slot <- part.firstSlot until end) words(slot >> 5) |= 1 << (slot & 31)
      }
      node.children.foreach(add)
    }
    nodes.foreach(add)
    words
  }
}
