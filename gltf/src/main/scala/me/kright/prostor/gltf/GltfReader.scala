package me.kright.prostor.gltf

import me.kright.prostor.gltf.json.GltfFile
import me.kright.prostor.model.{Model, ModelFiles, Node, Placement}

import java.lang.foreign.Arena
import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.util.Using

/** glTF 2.0, `.gltf` with the files beside it or `.glb`, into a model. */
object GltfReader {
  /**
   * Works on the thread of the caller. Images stay encoded. What cannot be read is a `ModelException`, what is left out is in `notes`.
   *
   * @param files    hears of this file and of those it names; the bytes are gone when this returns
   * @param maxBytes the limit of all that the file makes us take, itself and its buffers included
   */
  def read(file: Path, files: ModelFiles = new ModelFiles(), maxBytes: Long = 4L << 30)(using arena: Arena): Model = {
    val place = GltfPlace(String.valueOf(file.getFileName).nn)
    val limit = ByteLimit(maxBytes)
    Using.resource(Arena.ofConfined()) { temporary =>
      read(file, place, limit, files, temporary = LimitedArena(temporary, limit), result = LimitedArena(arena, limit))
    }
  }

  /** The files that `file` is made of, whole and normal: itself, then the buffers and images that it names, each once, whether they are there or not. Its JSON alone is read, whatever lies behind it.
   *
   * @throws ModelException if it cannot be read or names something else than files of its folder and below it */
  def filesOf(file: Path): ArraySeq[Path] = {
    val place = GltfPlace(String.valueOf(file.getFileName).nn)
    val whole = file.toAbsolutePath.normalize
    Using.resource(Arena.ofConfined()) { temporary =>
      given Arena = temporary
      val folder = GltfFolder(whole.resolveSibling(""))
      val json = GltfJson.parse[GltfFile](GltfFolder.reading(whole, place)(GltfContainer.json(whole, place)), place)
      val named = json.buffers.zipWithIndex.map((buffer, i) => (buffer.uri, place / s"buffer $i")) ++
        json.images.zipWithIndex.map((image, i) => (image.uri, place / GltfPlace.label("image", i, image.name)))
      (whole +: named.collect { case (Some(uri), own) if !GltfFolder.isData(uri) => folder.resolve(uri, own) }).distinct
    }
  }

  private def read(path: Path, place: GltfPlace, limit: ByteLimit, files: ModelFiles, temporary: LimitedArena, result: LimitedArena): Model = {
    val folderPath = path.toAbsolutePath.resolveSibling("")
    val folder = GltfFolder(folderPath, files)(using temporary)
    val container = GltfContainer.split(folder.read(path, place), place)
    val file = GltfJson.parse[GltfFile](container.json, place)
    requireVersion(file, place)
    GltfExtensions.refuseUnknown(file, place)

    val notes = mutable.ArrayBuffer.empty[String]
    val bytes = GltfBytes(file, folder, container.binary)
    val accessors = GltfAccessors(file, bytes)(using temporary)
    val materials = GltfMaterials(file, GltfTextures(file, GltfFolder(folderPath, files)(using result), bytes, notes)(using result), notes, place)
    val meshes = GltfMeshes(file, accessors, materials, notes, place)(using result)
    val nodes = GltfNodes(file, meshes, accessors, limit, notes, place)(using result).scene()

    if (file.animations.nonEmpty) notes += place.note(s"${file.animations.size} animations left out")
    if (file.cameras.nonEmpty) notes += place.note(s"${file.cameras.size} cameras left out")
    GltfExtensions.ignored(file).toVector.sorted.foreach(name => notes += place.note(s"$name ignored"))

    // with the extension: a node is often called as the file is
    val root = Node(place.file, Placement.id, parts = ArraySeq.empty, children = nodes)
    new Model(root, notes.to(ArraySeq))
  }

  private def requireVersion(file: GltfFile, place: GltfPlace): Unit = {
    val asset = file.asset
    if (!asset.version.startsWith("2.")) place.refuse(s"it is of glTF ${asset.version}, not 2.0")
    for (version <- asset.minVersion if version != "2.0") place.refuse(s"it needs glTF $version, not 2.0")
  }
}
