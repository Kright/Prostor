package me.kright.prostor.raytracing

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.pga3d.Pga3dVector
import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.scene.*
import me.kright.prostor.scene.cull.{ReadyVersionsFrame, VersionMade, WantedVersions}
import me.kright.prostor.scene.gpu.{ListOwnedPool, SceneBuffers, ScratchBuffer}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuAddress

/** The structures of [[SceneRays]] on a device that has them: a top one in every list, and under it the bottom ones that the GPU has asked for. */
private[raytracing] final class RayStructures(geometry: GeometryPool, compiler: ShaderCompiler, settings: () => RaySettings)(using device: VulkanDevice) extends ReadyVersions, AutoCloseable {
  import RayStructures.*

  private val scope = new CloseableScope
  private val builder = scope.addOrCloseScope(new VulkanStructureBuilder("rays/builder"))
  val bottoms: RayBottoms = scope.addOrCloseScope(new RayBottoms(geometry, builder))
  private val memory = scope.addOrCloseScope(new VulkanStructureMemory("rays/tops"))
  private val tops = scope.addOrCloseScope(new ListOwnedPool(() => new RayTop(memory)))
  private val allNews = scope.addOrCloseScope(new ListOwnedPool(() => new RayNews))
  private val gather = scope.addOrCloseScope(new GatherPass(compiler))
  /** those of the last [[follow]], from the first place on without holes */
  val instances: ScratchBuffer[VulkanStructureInstance] = scope.addOrCloseScope(new ScratchBuffer[VulkanStructureInstance]("rays/instances"))
  override val wanted: VulkanBuffer[Int] = scope.addOrCloseScope(new VulkanBuffer[Int]("rays/wanted", WantedVersions.words))
  private var ofVersions: VulkanBuffer[Int] | Null = null

  /** in the order of the calls */
  private val untold = new java.util.ArrayDeque[RayNews]()
  /** calls of [[prepare]] for frames */
  private var calls = 0
  private var stampsReadAt = 0
  private var lastThings = 0
  /** the most instances of late, falling slowly: viewpoints of one frame differ, and see each other's counts */
  private var expected = 1000

  /** the time of the last news */
  private var heardAt = 0
  /** they were of all that was missing */
  private var wereAll = false
  /** when [[bottoms]] forgot last what waited: news of before do not make up for it */
  private var forgotAt = 0
  /** the call before which nothing was asked for yet, or long ago */
  private var startedAt = 0
  private var isStarting = true
  /** frames on end that were selected without rays */
  private var rested = 0

  /** of things that are drawn in another version than their distance wants, by the last news */
  private val held = new java.util.HashSet[PooledMesh]()
  override val changed: java.util.Set[PooledMesh] = new java.util.HashSet[PooledMesh]()

  /** the settings of the last `select` */
  var used: RaySettings = settings()

  override def time: Int = calls

  override def metres: Double = used.metres

  override def made: VulkanBuffer[VersionMade] = bottoms.table.buffer

  override def stamps: VulkanBuffer[Int] = ofVersions.nn

  def things: Int = lastThings

  def bytes: Long = bottoms.allocatedBytes + memory.allocatedBytes + builder.allocatedBytes

  /** rays are not there yet: until then nothing waits for a structure */
  def isBeginning: Boolean = isStarting

  def pending: Int = if (rested == 0 && calls > 0 && (isStarting || !hasHeardAll)) Math.max(bottoms.pending, 1) else bottoms.pending

  override def prepare(list: VulkanCommandList, seen: SceneSelection, isFrame: Boolean): GpuAddress[ReadyVersionsFrame] = {
    if (isFrame) {
      used = settings()
      changed.clear()
    }
    if (used.perPixel == 0) {
      if (isFrame) rest()
      GpuAddress(0L)
    } else {
      list.enterScope("rays")
      try {
        if (isFrame) build(list, seen.buffers) else bottoms.send(list, seen.buffers)
        fitStamps(list, seen.buffers.versions.count)
        tellOf(list, seen, isFrame)
      } finally list.leaveScope()
    }
  }

  override def heard(list: VulkanCommandList): Unit = {
    val news = allNews.take(list)
    news.begin(calls)
    untold.add(news)
    news.readWanted(list, wanted)
    if (calls - stampsReadAt >= callsBetweenStamps) {
      stampsReadAt = calls
      news.readStamps(list, stamps)
    }
  }

  override def isReady(node: SceneNode, since: Int): Boolean = used.perPixel == 0 || isStarting || (heardAt > since && hasHeardAll && !isAnyAsked(node))

  /** @return a structure of what is around the viewpoint of `seen`, after [[prepare]] of it */
  def follow(list: VulkanCommandList, seen: SceneSelection): VulkanStructure = {
    val room = Math.min(2L * seen.objectCount, expected + expected / 4 + 64).toInt
    val top = tops.take(list)
    top.begin(room)
    val into = instances.reserve(room)
    gather.record(list, seen, used.metres, kindsOf(list, seen), made, into, room)
    list.reads(into).build("rays/top", builder)(_.instances(top.structure, into, room))
    top.structure
  }

  override def close(): Unit = {
    val last = ofVersions
    if (last != null) last.close()
    scope.close()
  }

  private def rest(): Unit = {
    rested += 1
    changed.addAll(held)
    held.clear()
    if (rested == callsToStartAnew) isStarting = true
  }

  private def build(list: VulkanCommandList, buffers: SceneBuffers): Unit = {
    if (isStarting && rested > 0) startedAt = calls
    rested = 0
    tell()
    calls += 1
    if (bottoms.build(list, buffers, used.trianglesAFrame)) forgotAt = calls
    for (i <- FastRange(bottoms.lastBuilt.size)) {
      val bottom = bottoms.lastBuilt.get(i)
      if (!wereAll || held.contains(bottom.mesh)) change(bottom)
    }
    if (isStarting && (isAllThere(since = startedAt) || calls - startedAt > callsToForget)) isStarting = false
    list.clear(wanted, first = 0, WantedVersions.headerWords)
  }

  private def tellOf(list: VulkanCommandList, seen: SceneSelection, isFrame: Boolean): GpuAddress[ReadyVersionsFrame] = {
    val kinds = kindsOf(list, seen)
    val (eye, origin) = (seen.viewpoint.position, seen.viewpoint.origin)
    list.write(ReadyVersionsFrame(
      made = made.address,
      kinds = kinds,
      stamps = stamps.output,
      wanted = wanted.output,
      // by its numbers: HotSpot does not take the object of a difference away here
      eye = Pga3dVector(eye.x - origin.x, eye.y - origin.y, eye.z - origin.z),
      metres = used.metres.toFloat,
      time = if (isFrame) calls else 0,
      binds = if (isStarting) 0 else 1))
  }

  private def kindsOf(list: VulkanCommandList, seen: SceneSelection): GpuAddress[Int] =
    list.write(seen.bucketCount + 1)(bucket => if (bucket == 0) 0 else RayThing.kindOf(seen.bucket(bucket), used.hasGlass))

  /** what is missing and [[bottoms]] were not asked for came in the last few frames */
  private def hasHeardAll: Boolean = wereAll && heardAt >= forgotAt

  private def isAllThere(since: Int): Boolean = heardAt > since && hasHeardAll && bottoms.pending == 0

  private def isAnyAsked(node: SceneNode): Boolean = {
    node.parts.exists(part => bottoms.isAsked(part.mesh)) || node.children.exists(isAnyAsked)
  }

  private def tell(): Unit = while (!untold.isEmpty && untold.getFirst.nn.isAwaited) {
    val news = untold.removeFirst.nn
    val (found, stamps) = (news.wanted, news.stamps)
    // before what is new is asked for: these stamps do not know of it
    if (stamps != null) bottoms.forget(stamps, since = WantedVersions.stampsATime * (news.time - callsToForget))
    if (found != null) {
      lastThings = WantedVersions.things(found)
      expected = Math.max(WantedVersions.drawn(found), expected - expected / 64)
      val missing = WantedVersions.missing(found)
      held.clear()
      for (i <- FastRange(Math.min(missing, WantedVersions.mostMissing))) {
        val version = WantedVersions.missing(found, i)
        bottoms.ask(version)
        if (WantedVersions.isHolding(found, i)) hold(version, news.time)
      }
      wereAll = missing <= WantedVersions.mostMissing
      heardAt = news.time
    }
    news.tell()
  }

  /** @param since it was missing then */
  private def hold(version: Int, since: Int): Unit = {
    val bottom = bottoms.of(version)
    if (bottom == null) {
      val mesh = geometry.meshOf(version)
      if (mesh != null) held.add(mesh)
    } else if (bottom.toldAt <= since) change(bottom)
  }

  private def change(bottom: RayBottom): Unit = {
    bottom.toldAt = calls
    changed.add(bottom.mesh)
  }

  private def fitStamps(list: VulkanCommandList, versions: Int): Unit = {
    val before = ofVersions
    if (before == null || before.count < versions) {
      val longer = new VulkanBuffer[Int]("rays/stamps", versions)
      // an upload, for it is there even if the list is given up
      longer.closeOnFailure(device.uploads.writeBytes(longer.all)(_.fill(0)))
      if (before != null) {
        list.copy(before.all, longer.slice(0, before.count))
        before.close()
      }
      ofVersions = longer
    }
  }
}


private[raytracing] object RayStructures {
  /** without being drawn or wanted, after which a structure is freed */
  inline val callsToForget = 600
  private inline val callsBetweenStamps = 128
  /** Switched off for a shorter time rays go on with what they had: in a tenth of a second little new comes. */
  private inline val callsToStartAnew = 8
}
