package me.kright.prostor.scene

import me.kright.gametools.mathutil.FastRange
import me.kright.gametools.util.{CloseableScope, closeOnFailure}
import me.kright.prostor.model.{Mesh, PositionStream, SurfaceStream}
import me.kright.prostor.scene.gpu.{GeometryRanges, GrowingBuffer, ObjectExtra, PooledStreams, RangePool, RecordChanges, SharedResources}
import me.kright.prostor.vulkan.*
import me.kright.prostor.vulkan.struct.GpuStruct

import java.lang.foreign.MemorySegment
import java.util.concurrent.ConcurrentSkipListMap
import java.util.concurrent.atomic.AtomicLong
import scala.collection.immutable.ArraySeq

/** Vertices, indices and versions of all meshes of a scene, in buffers that one draw call reads whole. Any thread.
 *
 * @param sceneRoom of `SceneSizes` the buffers begin and grow, by `SceneLimits` they are as long as they get from the start
 * @param hasMeshlets whether [[Mesh.meshlets]] are kept too */
final class GeometryPool(compiler: ShaderCompiler, sceneRoom: SceneSizes | SceneLimits = SceneSizes(), val hasMeshlets: Boolean = false)(using device: VulkanDevice) extends AutoCloseable {
  private val limits = SceneLimits.among(sceneRoom)
  private val start = SceneLimits.sizesOf(sceneRoom)
  /** What there is room for; without [[SceneLimits]] what a scene can hold at all. */
  val room: GeometrySize = if (limits == null) GeometrySize.most else limits.geometry

  private val scope = new CloseableScope
  val positions: GrowingBuffer[VulkanBuffer[VertexPosition]] = scope.addOrCloseScope(GrowingBuffer.of("scene/positions", start.vertices))
  val surfaces: GrowingBuffer[VulkanBuffer[VertexSurface]] = scope.addOrCloseScope(GrowingBuffer.of("scene/surfaces", start.vertices))
  /** In words of four bytes: indices of 32 bits, those of 16 by two, and colours, a [[VertexColor]] each; meshlets if they are kept. */
  val indices: GrowingBuffer[VulkanIndexBuffer] = scope.addOrCloseScope(GrowingBuffer.ofIndices("scene/indices", VulkanIndexType.UInt32, start.indexWords))
  val versions: GrowingBuffer[VulkanBuffer[LodVersion]] = scope.addOrCloseScope(GrowingBuffer.of("scene/versions", start.versions))
  /** of the version of the same number; null if they are not kept */
  val versionMeshlets: GrowingBuffer[VulkanBuffer[VersionMeshlets]] | Null =
    if (hasMeshlets) scope.addOrCloseScope(GrowingBuffer.of("scene/version_meshlets", start.versions)) else null

  val vertexNumbers: RangePool = new RangePool("scene/vertices", room.vertices.toInt)
  /** in [[indices]] */
  val wordNumbers: RangePool = new RangePool("scene/indices", room.words.toInt)
  val versionNumbers: RangePool = new RangePool("scene/versions", room.versions.toInt)

  private val meshes = new SharedResources[Mesh, PooledMesh]
  /** by the first version */
  private val byVersion = new ConcurrentSkipListMap[Integer, PooledMesh]
  private val changeCount = new AtomicLong
  private val versionChanges = scope.addOrCloseScope(RecordChanges(versions, compiler))
  private val meshletChanges = if (versionMeshlets == null) null else scope.addOrCloseScope(RecordChanges(versionMeshlets, compiler))
  /** for [[RecordChanges.scatter]] */
  private[scene] val recordChanges: ArraySeq[RecordChanges[?]] = ArraySeq(versionChanges) ++ Option(meshletChanges)
  /** held by who takes ranges: a mesh gets all of its own or none */
  private val taking = new Object
  writeVersions(versionNumbers.take(1), count = 1)(_ => LodVersion.end, _ => VersionMeshlets.none)

  /** copies the streams; the same `Mesh` object is one mesh here, until [[give]] was called as often as this, but one with bones: each has a
   * pose of its own
   *
   * @throws SceneLimitException when there is no room for it, before anything is copied */
  def take(mesh: Mesh): PooledMesh = if (mesh.bones != null) load(mesh) else meshes.take(mesh)(load(mesh))

  def give(mesh: PooledMesh): Unit = if (mesh.mesh.bones != null) mesh.close() else meshes.give(mesh.mesh)

  /** whether several models have it */
  private[scene] def isShared(mesh: PooledMesh): Boolean = meshes.usersOf(mesh.mesh) > 1

  /** with what is [[returning]] */
  def taken: GeometrySize = GeometrySize(vertexNumbers.taken, wordNumbers.taken, versionNumbers.taken)

  /** of meshes that are closed, and free when all frames that may read them are done */
  def returning: GeometrySize = GeometrySize(vertexNumbers.returning, wordNumbers.returning, versionNumbers.returning)

  /** The share taken of that buffer which is the fullest, if `more` came: one mesh, or many together. A pool with holes has room for each mesh of up to 0.3 % of
   * it while this is under 0.85. */
  def fillWith(more: GeometrySize): Double = Math.max(
    Math.max((vertexNumbers.taken + more.vertices) / room.vertices.toDouble, (wordNumbers.taken + more.words) / room.words.toDouble),
    (versionNumbers.taken + more.versions) / room.versions.toDouble)

  def fill: Double = fillWith(GeometrySize.zero)

  /** Whether there are holes for one such mesh now. */
  def fits(mesh: GeometrySize): Boolean =
    mesh.vertices <= vertexNumbers.longest && mesh.words <= wordNumbers.longest && mesh.versions <= versionNumbers.longest

  /** what it takes here, for [[fits]] */
  def sizeOf(mesh: Mesh): GeometrySize = {
    val plain = GeometrySize.of(mesh)
    if (hasMeshlets) plain + GeometrySize.ofMeshlets(mesh) else plain
  }

  /** whose version it is; null for a number that no mesh has now */
  def meshOf(version: Int): PooledMesh | Null = {
    val found = byVersion.floorEntry(version)
    if (found == null || version >= found.getValue.firstVersion + found.getValue.versionCount) null else found.getValue
  }

  /** grows with every mesh that comes, goes or gets other versions: while it stays, [[meshOf]] says what it said */
  def changes: Long = changeCount.get

  /** the newest of all buffers have all that was there before, from here on in `list` */
  def complete(list: VulkanCommandList): Unit = {
    positions.complete(list)
    surfaces.complete(list)
    indices.complete(list)
    versions.complete(list)
    if (versionMeshlets != null) versionMeshlets.complete(list)
  }

  def memory: ArraySeq[SceneMemory] = ArraySeq(
    positions.memory(vertexNumbers.taken),
    surfaces.memory(vertexNumbers.taken),
    indices.memory(wordNumbers.taken),
    versions.memory(versionNumbers.taken)) ++ Option(versionMeshlets).map(_.memory(versionNumbers.taken))

  override def close(): Unit = scope.close()

  /** By one step of the queue of what is closed for all three: it frees some of them a frame. */
  private def giveLater(ranges: GeometryRanges): Unit = {
    val size = ranges.size
    vertexNumbers.leave(size.vertices.toInt)
    wordNumbers.leave(size.words.toInt)
    if (size.versions > 0) versionNumbers.leave(size.versions.toInt)
    device.lifetimes.closeLater { () =>
      vertexNumbers.giveLeft(ranges.firstVertex, size.vertices.toInt)
      wordNumbers.giveLeft(ranges.firstWord, size.words.toInt)
      if (size.versions > 0) versionNumbers.giveLeft(ranges.firstVersion, size.versions.toInt)
    }
  }

  /** Copies other versions of a mesh that is here, for [[replace]] or [[forget]].
   *
   * @throws SceneLimitException as [[take]] */
  private[scene] def copyStreams(mesh: Mesh): PooledStreams = {
    val scope = new CloseableScope
    scope.closeOnFailure(copy(mesh, sizeOf(mesh).copy(versions = 0), scope))
  }

  private[scene] def forget(streams: PooledStreams): Unit = giveLater(streams.ranges)

  /** `mesh` is drawn by these from the next list on. By the thread that changes the scene. */
  private[scene] def replace(mesh: PooledMesh, streams: PooledStreams): Unit = {
    val before = mesh.streams
    mesh.streams = streams
    mesh.isRewritten = true
    if (streams.mostMeshlets > 0) mesh.isCut = true
    for (i <- FastRange(mesh.versionCount)) versionChanges(mesh.firstVersion + i) = recordAt(streams, i, mesh.measuredRadius)
    if (meshletChanges != null) for (i <- FastRange(mesh.versionCount)) meshletChanges(mesh.firstVersion + i) = meshletsAt(streams, i)
    giveLater(before.ranges.streams)
    changeCount.incrementAndGet()
  }

  /** The errors of versions are shares of a radius, and a mesh that bends has another now. A tenth is nothing to the choice of a version. By the thread that changes the scene. */
  private[scene] def measure(mesh: PooledMesh): Unit = {
    val radius = mesh.sphere.r
    if (mesh.lodCount > 1 && Math.abs(radius - mesh.measuredRadius) > 0.1 * mesh.measuredRadius) {
      mesh.measuredRadius = radius
      mesh.isRewritten = true
      for (i <- FastRange(mesh.versionCount)) versionChanges(mesh.firstVersion + i) = recordAt(mesh.streams, i, radius)
    }
  }

  /** by the thread that changes the scene, if [[replace]] or [[measure]] was called for it */
  private[scene] def giveBack(mesh: PooledMesh): Unit = {
    if (mesh.isRewritten) for (i <- FastRange(mesh.versionCount)) {
      versionChanges.forget(mesh.firstVersion + i)
      if (meshletChanges != null) meshletChanges.forget(mesh.firstVersion + i)
    }
    byVersion.remove(mesh.firstVersion)
    changeCount.incrementAndGet()
    giveLater(mesh.streams.ranges.copy(size = mesh.streams.ranges.size.copy(versions = mesh.versionCount), firstVersion = mesh.firstVersion))
  }

  private def takeRanges(mesh: Mesh, size: GeometrySize): GeometryRanges = taking.synchronized {
    if (!fits(size)) refuse(mesh, size)
    GeometryRanges(size, vertexNumbers.take(size.vertices.toInt), wordNumbers.take(size.words.toInt),
      firstVersion = if (size.versions == 0) 0 else versionNumbers.take(size.versions.toInt))
  }

  private def refuse(mesh: Mesh, size: GeometrySize): Nothing = {
    def lack(count: Long, of: String, numbers: RangePool, remedy: String): Option[String] = {
      val longest = numbers.longest
      if (count <= longest) None
      else Some(s"$count $of in a row, and at most $longest are free so, of ${numbers.limit} ${numbers.taken} are taken$remedy")
    }

    val isLimited = limits != null
    val lacks = lack(size.vertices, "vertices", vertexNumbers, if (isLimited) ", more by a larger `vertexShare`" else "") ++
      lack(size.words, "words of indices and colours", wordNumbers, if (isLimited) ", more by a smaller `vertexShare`" else "") ++
      lack(size.versions, "records of versions", versionNumbers, "")
    val back = returning.bytes
    throw new SceneLimitException(mesh.toString, size.bytes, s"$mesh takes ${size.bytes} bytes and does not fit: ${lacks.mkString("; ")}. " +
      (if (back > 0) s"$back bytes come back when the frames that may read closed meshes are done. " else "") +
      s"Close models that are not needed${if (isLimited) ", or give the scene more `geometryBytes` of `SceneLimits`" else ""}")
  }

  private def load(mesh: Mesh): PooledMesh = {
    val scope = new CloseableScope
    scope.closeOnFailure {
      val size = sizeOf(mesh)
      val streams = copy(mesh, size, scope)
      val made = new PooledMesh(mesh, streams, this)
      writeVersions(made.firstVersion, size.versions.toInt)(recordAt(streams, _, made.measuredRadius), meshletsAt(streams, _))
      byVersion.put(made.firstVersion, made)
      changeCount.incrementAndGet()
      made
    }
  }

  /** @param taken gives the ranges back */
  private def copy(mesh: Mesh, size: GeometrySize, taken: CloseableScope): PooledStreams = {
    val ranges = takeRanges(mesh, size)
    taken.onClose(giveLater(ranges))
    import ranges.{firstVertex, firstWord}
    write(positions, firstVertex, PositionStream.stride, mesh.positions.memory)
    write(surfaces, firstVertex, SurfaceStream.stride, mesh.surface.memory)
    write(indices, firstWord, GeometrySize.wordBytes, mesh.indices.memory)

    val afterIndices = firstWord + GeometrySize.indexWords(mesh.indices.size, mesh.indices.wide).toInt
    val colorStream = mesh.colors
    val colorShift = if (colorStream == null) ObjectExtra.noColors
      else {
        write(indices, afterIndices, GeometrySize.wordBytes, colorStream.memory)
        afterIndices - firstVertex
      }
    val firstBone = if (colorStream == null) afterIndices else afterIndices + mesh.positions.size
    val boneStream = mesh.bones
    if (boneStream != null) {
      write(positions, firstVertex + mesh.positions.size, PositionStream.stride, mesh.positions.memory)
      write(surfaces, firstVertex + mesh.positions.size, SurfaceStream.stride, mesh.surface.memory)
      write(indices, firstBone, GeometrySize.wordBytes, boneStream.memory)
    }
    // a mesh with bones has none
    val firstMeshlet = if (hasMeshlets && mesh.meshlets != null) firstBone else PooledStreams.noMeshlets
    if (firstMeshlet != PooledStreams.noMeshlets) write(indices, firstMeshlet, GeometrySize.wordBytes, mesh.meshlets.nn.pieces.memory)
    new PooledStreams(mesh, ranges, firstIndex = if (mesh.indices.wide) firstWord else 2 * firstWord, colorShift, firstBone, firstMeshlet)
  }

  /** the record `i` of a mesh among its chains */
  private def recordAt(streams: PooledStreams, i: Int, radius: Double): LodVersion = {
    val lod = PooledMesh.lodOf(i, streams.lodCount)
    if (lod >= 0) streams.record(lod, radius)
    else LodVersion.endOf(last = if (i == streams.lodCount) i - 1 else PooledMesh.lodOf(i - 1, streams.lodCount), finest = streams.mesh.firstLod)
  }

  /** beside [[recordAt]] */
  private def meshletsAt(streams: PooledStreams, i: Int): VersionMeshlets = {
    val lod = PooledMesh.lodOf(i, streams.lodCount)
    if (lod >= 0) streams.meshlets(lod) else VersionMeshlets.none
  }

  /** @param elementBytes of the buffer; the last element may be filled in part */
  private def write(buffer: GrowingBuffer[?], first: Int, elementBytes: Int, stream: MemorySegment): Unit = {
    val count = Math.ceilDiv(stream.byteSize, elementBytes).toInt
    buffer.reserve(first + count)
    val atOnce = GeometryPool.pieceBytes / elementBytes
    for (from <- 0 until count by atOnce) {
      val firstByte = from.toLong * elementBytes
      val piece = stream.asSlice(firstByte, Math.min(atOnce.toLong * elementBytes, stream.byteSize - firstByte))
      device.uploads.awaitRoom(piece.byteSize) {
        buffer.write(first + from, Math.ceilDiv(piece.byteSize, elementBytes).toInt)(_.copyFrom(piece))
      }
    }
  }

  private def writeVersions(first: Int, count: Int)(version: Int => LodVersion, meshlets: Int => VersionMeshlets): Unit = {
    versions.reserve(first + count)
    versions.write(first, count)(GpuStruct.writeAll[LodVersion](count, _, offset = 0)(version(_)))
    if (versionMeshlets != null) {
      versionMeshlets.reserve(first + count)
      versionMeshlets.write(first, count)(GpuStruct.writeAll[VersionMeshlets](count, _, offset = 0)(meshlets(_)))
    }
  }
}


private[scene] object GeometryPool {
  /** of a long stream, so that its copies go with several frames */
  private inline val pieceBytes = 4 << 20
}
