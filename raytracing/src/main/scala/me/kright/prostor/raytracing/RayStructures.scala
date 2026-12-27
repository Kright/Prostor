package me.kright.prostor.raytracing

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.scene.*
import me.kright.prostor.scene.gpu.{ListOwnedPool, ScratchBuffer}
import me.kright.prostor.vulkan.*

/** The structures of [[SceneRays]] on a device that has them: a top one in every list, and under it the bottom ones that the GPU has asked for. */
private[raytracing] final class RayStructures(geometry: GeometryPool, compiler: ShaderCompiler)(using device: VulkanDevice) extends AutoCloseable {
  import RayStructures.*

  private val scope = new CloseableScope
  private val builder = scope.addOrCloseScope(new VulkanStructureBuilder("rays/builder"))
  val bottoms: RayBottoms = scope.addOrCloseScope(new RayBottoms(geometry, builder))
  private val memory = scope.addOrCloseScope(new VulkanStructureMemory("rays/tops"))
  private val tops = scope.addOrCloseScope(new ListOwnedPool(() => new RayTop(memory)))
  private val gather = scope.addOrCloseScope(new GatherPass(compiler))
  private val instances = scope.addOrCloseScope(new ScratchBuffer[VulkanStructureInstance]("rays/instances"))
  private val answer = scope.addOrCloseScope(new VulkanBuffer[Int]("rays/answer", RayAnswer.words))
  private var stamps: VulkanBuffer[Int] | Null = null

  /** in the order of the calls */
  private val untold = new java.util.ArrayDeque[RayTop]()
  /** calls of [[follow]] */
  private var time = 0
  private var stampsReadAt = 0
  private var lastThings = 0
  /** the most things of late, falling slowly: viewpoints of one frame differ, and see each other's counts */
  private var expected = 1000

  def things: Int = lastThings

  def bytes: Long = bottoms.allocatedBytes + memory.allocatedBytes + builder.allocatedBytes

  /** @return a structure of what is around the viewpoint of `seen`, which has objects */
  def follow(list: VulkanCommandList, seen: SceneSelection, metres: Double, hasGlass: Boolean, budget: Int): VulkanStructure = {
    tell()
    time += 1
    bottoms.build(list, seen.buffers, budget)
    fitStamps(list, seen.buffers.versions.count)

    val room = Math.min(seen.objectCount, expected + expected / 4 + 64)
    val top = tops.take(list)
    top.begin(room, time)
    untold.add(top)
    val into = instances.reserve(room)
    gather.record(list, seen, metres, hasGlass, bottoms.table.buffer, stamps.nn, answer, into, room, time)
    list.reads(into).build("rays/top", builder)(_.instances(top.structure, into, room))

    top.readAnswer(list, answer)
    if (time - stampsReadAt >= callsBetweenStamps) {
      stampsReadAt = time
      top.readStamps(list, stamps.nn)
    }
    top.structure
  }

  override def close(): Unit = {
    val last = stamps
    if (last != null) last.close()
    scope.close()
  }

  private def tell(): Unit = while (!untold.isEmpty && untold.getFirst.nn.isAwaited) {
    val top = untold.removeFirst.nn
    val (found, stamps) = (top.answer, top.stamps)
    // before what is new is asked for: these stamps do not know of it
    if (stamps != null) bottoms.forget(stamps, since = top.time - callsToForget)
    if (found != null) {
      lastThings = RayAnswer.things(found)
      expected = Math.max(lastThings, expected - expected / 64)
      for (i <- FastRange(RayAnswer.missingCount(found))) bottoms.ask(RayAnswer.missing(found, i))
    }
    top.tell()
  }

  private def fitStamps(list: VulkanCommandList, versions: Int): Unit = {
    val before = stamps
    if (before == null || before.count < versions) {
      val longer = new VulkanBuffer[Int]("rays/stamps", versions)
      // an upload, for it is there even if the list is given up
      longer.closeOnFailure(device.uploads.writeBytes(longer.all)(_.fill(0)))
      if (before != null) {
        list.copy(before.all, longer.slice(0, before.count))
        before.close()
      }
      stamps = longer
    }
  }
}


private[raytracing] object RayStructures {
  /** without being met, after which a structure is freed */
  inline val callsToForget = 600
  private inline val callsBetweenStamps = 128
}
