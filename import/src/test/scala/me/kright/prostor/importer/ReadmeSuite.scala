package me.kright.prostor.importer

import me.kright.prostor.gltf.GltfReader
import me.kright.prostor.model.Model
import org.scalatest.funsuite.AnyFunSuite

import java.lang.foreign.Arena
import java.nio.file.{Files, Path}
import java.util.concurrent.Executor
import scala.util.Using

class ReadmeSuite extends AnyFunSuite {
  def load(file: Path, executor: Executor, cache: ModelCache)(using Arena): Model =
    cache.load(ModelSource.whole(file)(files => GltfReader.read(file, files)), executor)

  def loadAlways(file: Path, executor: Executor)(using Arena): Model =
    Using.resource(Arena.ofShared()) { raw =>
      ModelImport.prepare(GltfReader.read(file)(using raw), executor)
    }

  test("the example runs, and nothing of its result is in the memory of the file") {
    val folder = Files.createTempDirectory("prostor-cache")
    given Arena = Arena.ofAuto()
    val file = Path.of("../gltf/src/test/resources/khronos/BoxVertexColors.glb")
    val made = TestExecutors.pool(threads = 4)(loadAlways(file, _))
    for (_ <- 0 until 2) ModelAssertions.assertSameModel(TestExecutors.pool(threads = 4)(load(file, _, ModelCache(folder))), made, "out of the cache")
    ModelAssertions.parts(made).foreach(part => MeshAssertions.assertSound(part.mesh))
    TestFolders.delete(folder)
  }

  test("the example that runs is the one of the README") {
    val listing = """(?s)```scala\n(.*?)\n```""".r.findFirstMatchIn(Files.readString(Path.of("README.md"))).get.group(1).nn
    val source = Files.readString(Path.of("src/test/scala/me/kright/prostor/importer/ReadmeSuite.scala"))
    assert(plain(source).contains(plain(listing)))
  }

  /** without indents and comments */
  private def plain(text: String): String =
    text.linesIterator.map(_.replaceFirst(" +// .*", "").nn.trim).mkString("\n")
}
