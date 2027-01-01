package me.kright.prostor.importer

import me.kright.prostor.importer.cache.{Checksum, PackedCutHead, PackedHead, PackedImage, PackedLevels, PackedMaterials, PackedMesh, PackedNode, PackedPart, PackedPiece, SealedBlock, SourceFile}
import me.kright.prostor.model.*

import java.io.{BufferedOutputStream, EOFException}
import java.lang.foreign.{Arena, MemorySegment}
import java.nio.channels.{Channels, FileChannel}
import java.nio.file.StandardOpenOption.{CREATE_NEW, WRITE}
import java.nio.file.{Files, Path}
import java.util.HexFormat
import java.util.concurrent.Executor
import java.util.concurrent.atomic.{AtomicInteger, AtomicReferenceArray}
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** A prepared model in a file: a head that tells of all, then the streams of its meshes from the coarsest versions on, so that a beginning of the
 * file is the whole model from afar. Its images are files of an [[ImageCache]].
 *
 * What is wrong with a file is a `RuntimeException` or an `IOException`, whatever is in it. */
final class PackedModel private(val file: Path, val head: PackedHead, meshletCounts: ArraySeq[ArraySeq[Int]], headBytes: Int) {
  /** all of it */
  val whole: PackedLevels = PackedLevels(head.meshes.map(_ => 0), head.images.map(_ => 0))

  /** the same, renamed */
  private[importer] def at(other: Path): PackedModel = new PackedModel(other, head, meshletCounts, headBytes)

  /** What is enough where a pixel covers `grain` metres of the model: of each mesh the coarsest version that errs by less and those after it, of each image the first level
   * whose texels are no smaller and those after it. */
  def levelsFor(grain: Double): PackedLevels = {
    if (!(grain >= 0)) throw new IllegalArgumentException(s"a grain of $grain metres")
    PackedLevels(head.meshes.map(_.lodFor(grain)), head.images.zip(head.texels).map((image, texel) => image.levelFor(texel, grain)))
  }

  /** how many meshlets this version of a mesh and all coarser ones have, none if it is not cut */
  def meshletCountFrom(mesh: Int, lod: Int): Int = meshletCounts(mesh).drop(lod).sum

  /** Reads the streams and the images, on this thread and on those that the executor has free.
   *
   * @param tell   as of [[ModelImport]]
   * @param memory of `Arena.ofShared` or `ofAuto`; all of the result lies there */
  def read(images: ImageCache, executor: Executor, tell: (Int, Int) => Unit = (_, _) => ())(using memory: Arena): Model = {
    val total = head.images.size + 1
    tell(0, total)
    val model = readLevels(whole, images, executor, ready => tell(ready, total)).model
    tell(total, total)
    model
  }

  /** @param tell gets how many images are ready
   *  @return beside the model its meshes by their numbers in the head; of others than [[whole]] they tell what is [[Mesh.missing]] */
  def readLevels(levels: PackedLevels, images: ImageCache, executor: Executor, tell: Int => Unit = _ => ())
                (using memory: Arena): (model: Model, meshes: ArraySeq[Mesh]) = {
    val read = readParts(head.meshes.indices, head.images.indices, levels, images, executor, tell)
    (model = new Model(treeOf(read.meshes, head.materials.read(read.images)), head.notes), meshes = read.meshes)
  }

  /** What `after` has otherwise than `before`: meshes with their numbers in the head, and images. */
  def readChanged(before: PackedLevels, after: PackedLevels, images: ImageCache, executor: Executor)
                 (using memory: Arena): (meshes: ArraySeq[(number: Int, mesh: Mesh)], images: ArraySeq[TexelImage]) = {
    val ofMeshes = changed(before.lods, after.lods)
    val read = readParts(ofMeshes, changed(before.levels, after.levels), after, images, executor, _ => ())
    (meshes = ofMeshes.zip(read.meshes).map((number, mesh) => (number = number, mesh = mesh)), images = read.images)
  }

  private def changed(before: ArraySeq[Int], after: ArraySeq[Int]): ArraySeq[Int] = before.indices.filter(i => before(i) != after(i)).to(ArraySeq)

  private def readParts(ofMeshes: Seq[Int], ofImages: Seq[Int], levels: PackedLevels, images: ImageCache, executor: Executor, tell: Int => Unit)
                       (using Arena): (meshes: ArraySeq[Mesh], images: ArraySeq[TexelImage]) = {
    require(head.pieces.map(piece => (piece.mesh, piece.lod)).toSet.size == head.meshes.map(_.lods.size).sum, "its pieces are not those of its meshes")
    val sizes = head.pieces.map(piece => PackedModel.bytesOf(head.meshes(piece.mesh), meshletCounts(piece.mesh), piece.lod))
    val starts = sizes.scanLeft(headBytes.toLong)(_ + _)
    require(starts.last == Files.size(file), s"it has ${Files.size(file)} bytes, not ${starts.last}")

    val streams = ofMeshes.map(number => number -> MeshStreams.allocate(head.meshes(number), levels.lods(number), meshletCounts(number))).toMap
    val prepared = new AtomicReferenceArray[TexelImage](ofImages.size)
    val ready = new AtomicInteger
    val jobs = new ImportJobs(executor)
    for (i <- ofImages.indices) jobs.push { () =>
      prepared.set(i, images.read(head.images(ofImages(i)), levels.levels(ofImages(i))))
      tell(ready.incrementAndGet())
    }
    val wanted = head.pieces.map(piece => streams.contains(piece.mesh) && piece.lod >= levels.lods(piece.mesh))
    for (run <- runs(sizes, wanted)) jobs.push(() => readPieces(run, streams, starts(run.head)))
    jobs.run()
    (meshes = ofMeshes.map(streams(_).toMesh).to(ArraySeq), images = ArraySeq.tabulate(ofImages.size)(prepared.get(_)))
  }

  /** numbers of wanted pieces that lie one after another, some megabytes in each run */
  private def runs(sizes: ArraySeq[Long], wanted: ArraySeq[Boolean]): ArraySeq[Range] = {
    val result = ArraySeq.newBuilder[Range]
    var (first, bytes) = (0, 0L)
    for (i <- sizes.indices) {
      if (!wanted(i)) first = i + 1
      else {
        bytes += sizes(i)
        if (bytes >= PackedModel.runBytes || i == sizes.size - 1 || !wanted(i + 1)) {
          result += first to i
          first = i + 1
          bytes = 0
        }
      }
    }
    result.result()
  }

  private def readPieces(run: Range, meshes: Map[Int, MeshStreams], start: Long): Unit = {
    val pieces = run.map(i => meshes(head.pieces(i).mesh).piece(head.pieces(i).lod))
    Using.resource(FileChannel.open(file)) { channel =>
      channel.position(start)
      val buffers = pieces.flatMap(_.flatMap(ByteBuffers.of)).toArray
      var first = 0
      while (first < buffers.length) {
        if (!buffers(first).hasRemaining) first += 1
        else if (channel.read(buffers, first, buffers.length - first) < 0) throw new EOFException(s"'$file' became shorter while it was read")
      }
    }
    for ((i, piece) <- run.zip(pieces)) {
      val told = head.pieces(i)
      require(Checksum.of(piece) == told.checksum, s"version ${told.lod} of mesh '${head.meshes(told.mesh).name}' is spoilt")
    }
  }

  private def treeOf(meshes: ArraySeq[Mesh], materials: ArraySeq[Material]): Node = {
    val following = head.nodes.iterator

    def next(): Node = {
      require(following.hasNext, "its tree of nodes is cut short")
      val node = following.next()
      require(node.childCount >= 0 && node.childCount < head.nodes.size, s"there are not ${node.childCount} nodes under '${node.name}'")
      val parts = node.parts.map(part => new MeshPart(meshes(part.mesh), materials(part.material), part.use))
      new Node(node.name, node.place, parts, ArraySeq.fill(node.childCount)(next()), node.copies)
    }

    val root = next()
    require(following.isEmpty, "it has nodes without a parent")
    root
  }
}


object PackedModel {
  /** To be raised with every change of code that makes other meshes, materials or nodes of the same file, a reader's too: files of before are then made anew. */
  val version = 9

  /** the first bytes of every file */
  private[importer] val signature = "PRMODEL\n"

  private val block = new SealedBlock[PackedHead](signature, version)

  /** Another layout, for models with meshlets alone: a cache without them stays what it was. */
  private lazy val cutBlock = new SealedBlock[PackedCutHead](signature, version)

  /** Of the version and the layout of the file, for its name.
   *
   * @param isCut whether it is of a model that was to be cut */
  def print(isCut: Boolean): String = if (isCut) printOfCut else printOfWhole

  private val printOfWhole = HexFormat.of.formatHex(block.print)
  private lazy val printOfCut = HexFormat.of.formatHex(cutBlock.print)

  /** so much is read at once by a thread */
  private inline val runBytes = 4L << 20

  /** @return null if the file is of another version */
  def open(file: Path): PackedModel | Null = {
    val whole = read(file, block)
    if (whole != null) new PackedModel(file, whole.value, meshletCounts = whole.value.meshes.map(_ => ArraySeq.empty), whole.bytes)
    else {
      val cut = read(file, cutBlock)
      if (cut == null) null else new PackedModel(file, cut.value.head, cut.value.meshletCounts, cut.bytes)
    }
  }

  private def read[T](file: Path, block: SealedBlock[T]): (value: T, bytes: Int) | Null = Using.resource(Files.newInputStream(file))(block.read)

  /** @param model   as [[ModelImport]] gives it
   *  @param imagesTo gets those of its images that it has not */
  def write(file: Path, model: Model, key: String, sources: ArraySeq[SourceFile], imagesTo: ImageCache): Unit = {
    val nodes = ArraySeq.newBuilder[PackedNode]
    val meshes = new NumberedSet[Mesh]
    val materials = new NumberedSet[Material]
    val images = new NumberedSet[TexelImage]

    def add(node: Node): Unit = {
      val parts = node.parts.map(part => PackedPart(meshes(part.mesh), materials(part.material), part.use))
      nodes += PackedNode(node.name, node.place, parts, node.children.size, node.copies)
      node.children.foreach(add)
    }

    add(model.root)
    val uses = new ModelUses(model)
    val packedMaterials = PackedMaterials(materials.all, images(_))
    images.all.foreach(imagesTo.keep)
    val streams = meshes.all.map(mesh => MeshStreams.of(mesh, uses.scaleOf(mesh), uses.isOfOwnSlot(mesh)))
    val versions = for ((mesh, number) <- streams.zipWithIndex; lod <- mesh.head.lods.indices) yield (number, lod)
    val pieces = versions.sortBy((mesh, lod) => -coarserError(streams(mesh).head, lod))
      .map((mesh, lod) => PackedPiece(mesh, lod, Checksum.of(streams(mesh).piece(lod))))
    val head = PackedHead(key, sources, model.notes, nodes.result(), streams.map(_.head), images.all.map(PackedImage(_)), images.all.map(uses.texelOf), packedMaterials, pieces)

    Using.resource(FileChannel.open(file, CREATE_NEW, WRITE)) { channel =>
      val out = new BufferedOutputStream(Channels.newOutputStream(channel))
      if (meshes.all.forall(_.meshlets == null)) block.write(head, out)
      else cutBlock.write(PackedCutHead(head, meshes.all.map(meshletCountsOf)), out)
      out.flush()
      for (piece <- pieces; part <- streams(piece.mesh).piece(piece.lod); bytes <- ByteBuffers.of(part)) while (bytes.hasRemaining) channel.write(bytes)
    }
  }

  /** who may err by so much needs this version no more: where it is less than all before, the file need not be read further */
  private def coarserError(mesh: PackedMesh, lod: Int): Double = if (lod == mesh.lods.size - 1) Double.PositiveInfinity else mesh.lods(lod + 1).error

  /** in each version */
  private def meshletCountsOf(mesh: Mesh): ArraySeq[Int] = {
    val meshlets = mesh.meshlets
    if (meshlets == null) ArraySeq.empty else mesh.lods.indices.map(meshlets.count).to(ArraySeq)
  }

  private def bytesOf(mesh: PackedMesh, meshletCounts: ArraySeq[Int], lod: Int): Long = {
    val ofVertex = PositionStream.stride + SurfaceStream.stride + (if (mesh.hasColors) ColorStream.stride else 0)
    val ofMeshlets = if (meshletCounts.isEmpty) 0L else meshletCounts(lod).toLong * MeshletStream.stride
    (mesh.vertexCounts(lod) - mesh.firstVertexOf(lod)).toLong * ofVertex + mesh.lods(lod).indexCount.toLong * IndexStream.stride(mesh.hasWideIndices) + ofMeshlets
  }
}
