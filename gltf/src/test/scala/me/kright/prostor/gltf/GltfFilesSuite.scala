package me.kright.prostor.gltf

import me.kright.prostor.model.{ModelException, ModelFiles}

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path}
import scala.collection.mutable.ArrayBuffer

/** which files a file of glTF is made of */
class GltfFilesSuite extends GltfSuite {
  private def namesOf(file: Path): Seq[String] = {
    val folder = file.toAbsolutePath.normalize.getParent
    GltfReader.filesOf(file).map(folder.relativize(_).toString.replace('\\', '/'))
  }

  private def ofImages(uris: String*): String =
    s"""{"asset":{"version":"2.0"},"buffers":[{"uri":"body%201.bin","byteLength":4},{"uri":"data:;base64,AAAA","byteLength":3}],"images":[${uris.map(uri => s"""{"uri":"$uri"}""").mkString(",")}]}"""

  test("itself first, then each buffer and image once by its name on the disk, there or not, used or not; what is in a URI is no file") {
    val file = write("house/house.gltf", ofImages("textures/wood%20%2B%201.png", "./textures/x/../wood + 1.png", "DATA:image/png;base64,AAAA", "gone.dds", "textures\\\\sph%C3%A8re.png").getBytes(UTF_8))
    assert(namesOf(file) == Seq("house.gltf", "body 1.bin", "textures/wood + 1.png", "gone.dds", "textures/sphère.png"))
  }

  test("a .glb is one file, or not if it names others; what lies behind its JSON is not read") {
    val alone = write("alone.glb", GltfBuilder.glb("""{"asset":{"version":"2.0"},"buffers":[{"byteLength":8}]}""", new Array[Byte](8)))
    assert(namesOf(alone) == Seq("alone.glb"))
    val bytes = GltfBuilder.glb("""{"asset":{"version":"2.0"},"images":[{"uri":"maps/paint.png"}]}""", new Array[Byte](8))
    // the kind of the second chunk
    bytes(bytes.length - 12) = 7
    assert(namesOf(write("open.glb", bytes)) == Seq("open.glb", "maps/paint.png"))
  }

  test("these are the files that a reading needs") {
    val builder = GltfBuilder()
    val positions = builder.accessor("VEC3", ComponentType.Float, Array[Double](0, 0, 0, 1, 0, 0, 0, 1, 0))
    val mesh = s""""meshes":[{"primitives":[{"attributes":{"POSITION":$positions}}]}],"nodes":[{"mesh":0}],"scenes":[{"nodes":[0]}]"""
    write("whole/tri angle.bin", builder.buffer.toByteArray)
    val file = write("whole/triangle.gltf", builder.json(mesh, Some("tri%20angle.bin")).getBytes(UTF_8))
    val needed = ArrayBuffer[Path]()
    GltfReader.read(file, new ModelFiles(needs = needed += _))
    assert(GltfReader.filesOf(file).map(_.toString) == needed.toSeq.map(_.toString) && GltfReader.filesOf(file).forall(Files.isRegularFile(_)))
  }

  test("a URI that leaves the folder is refused by its name, and so is a file that is gone, cut short or no glTF") {
    def problem(file: Path): String = intercept[ModelException](GltfReader.filesOf(file)).getMessage.nn

    assert(problem(write("out.gltf", ofImages("a.png", "..%2Fwall.png").getBytes(UTF_8))) == "out.gltf: image 1: the URI '../wall.png' leaves the folder of the file")
    assert(problem(write("web.gltf", ofImages("https://a.b/c.png").getBytes(UTF_8))).contains("has a scheme"))
    assert(problem(directory.resolve("gone.gltf")) == s"gone.gltf: there is no file '${directory.resolve("gone.gltf")}'")
    assert(problem(write("text.gltf", "no JSON".getBytes(UTF_8))).startsWith("text.gltf: the JSON"))
    val whole = GltfBuilder.glb("""{"asset":{"version":"2.0"}}""", new Array[Byte](8))
    for (length <- Seq(4, 11, 12, 19, 20, 30, whole.length - 1)) assert(problem(write("cut.glb", whole.take(length))).startsWith("cut.glb: the file "), length)
  }
}
