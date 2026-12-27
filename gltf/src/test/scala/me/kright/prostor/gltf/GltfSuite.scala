package me.kright.prostor.gltf

import me.kright.prostor.model.{Mesh, Model, ModelException}
import org.scalatest.funsuite.AnyFunSuite
import org.scalatest.{Assertion, BeforeAndAfterAll}

import java.lang.foreign.Arena
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.{Files, Path}
import java.util.Comparator
import scala.collection.immutable.ArraySeq

/** Files of a suite lie in a directory of its own, models in an arena of the garbage collector. */
abstract class GltfSuite extends AnyFunSuite with BeforeAndAfterAll {
  given Arena = Arena.ofAuto()

  val directory: Path = Files.createTempDirectory("prostor-gltf")

  override def afterAll(): Unit = {
    val paths = Files.walk(directory)
    try paths.sorted(Comparator.reverseOrder[Path]).forEach(Files.delete(_))
    finally paths.close()
  }

  def write(name: String, bytes: Array[Byte]): Path = {
    val file = directory.resolve(name)
    Files.createDirectories(file.getParent)
    Files.write(file, bytes)
  }

  def read(bytes: Array[Byte]): Model =
    GltfReader.read(write("test.gltf", bytes))

  def read(json: String): Model =
    read(json.getBytes(UTF_8))

  def refusal(bytes: Array[Byte], maxBytes: Long = 1L << 24): String =
    intercept[ModelException](GltfReader.read(write("test.gltf", bytes), maxBytes = maxBytes)).getMessage.nn

  def assertRefused(json: String, message: String): Assertion =
    assert(refusal(json.getBytes(UTF_8)) == message)

  /** x, y, z of corner after corner */
  def corners(mesh: Mesh): ArraySeq[Double] =
    ArraySeq.tabulate(mesh.indices.size)(mesh.indices(_)).flatMap { vertex =>
      ArraySeq(mesh.positions.x(vertex), mesh.positions.y(vertex), mesh.positions.z(vertex))
    }
}
