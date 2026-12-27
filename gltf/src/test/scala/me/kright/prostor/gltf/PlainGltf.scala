package me.kright.prostor.gltf

import me.kright.prostor.gltf.json.{GltfFile, NodeJson}
import me.kright.prostor.model.Model

import java.nio.{ByteBuffer, ByteOrder}
import scala.collection.mutable

/**
 * A second reader, slow and with nothing of the first one but the classes of JSON: matrices are 12 numbers multiplied by hand. It knows float
 * positions, indices of any type and triangles.
 */
final class PlainGltf(file: GltfFile, binary: Array[Byte]) {
  private type Matrix = Vector[Double]
  private val bytes = ByteBuffer.wrap(binary).order(ByteOrder.LITTLE_ENDIAN)

  def triangles: Vector[PlainTriangle] =
    file.scenes(file.scene.getOrElse(0)).nodes.toVector.flatMap(ofNode(_, Vector(1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0)))

  private def ofNode(index: Int, parent: Matrix): Vector[PlainTriangle] = {
    val node = file.nodes(index)
    val matrix = times(parent, ofJson(node))
    val own = node.mesh.toVector.flatMap(mesh => file.meshes(mesh).primitives).flatMap { primitive =>
      val positions = floats(primitive.attributes("POSITION"))
      val vertices = primitive.indices.fold(positions.indices.by(3).map(_ / 3).toVector)(whole)
      vertices.grouped(3).map { corners =>
        val front = if (determinant(matrix) < 0) Vector(corners(0), corners(2), corners(1)) else corners
        PlainTriangle(node.name.getOrElse(s"node $index"), front.flatMap(v => apply(matrix, positions.slice(3 * v, 3 * v + 3))))
      }
    }
    own ++ node.children.flatMap(ofNode(_, matrix))
  }

  private def ofJson(node: NodeJson): Matrix =
    node.matrix match {
      case Some(m) => Vector.tabulate(12)(i => m(i / 4 + i % 4 * 4))
      case None =>
        val t = node.translation.fold(Vector(0.0, 0.0, 0.0))(_.toVector)
        val s = node.scale.fold(Vector(1.0, 1.0, 1.0))(_.toVector)
        val q = node.rotation.fold(Vector(0.0, 0.0, 0.0, 1.0))(_.toVector)
        val length = Math.sqrt(q.map(a => a * a).sum)
        val Vector(x, y, z, w) = q.map(_ / length): @unchecked
        Vector(
          (1 - 2 * (y * y + z * z)) * s(0), 2 * (x * y - w * z) * s(1), 2 * (x * z + w * y) * s(2), t(0),
          2 * (x * y + w * z) * s(0), (1 - 2 * (x * x + z * z)) * s(1), 2 * (y * z - w * x) * s(2), t(1),
          2 * (x * z - w * y) * s(0), 2 * (y * z + w * x) * s(1), (1 - 2 * (x * x + y * y)) * s(2), t(2))
    }

  private def times(a: Matrix, b: Matrix): Matrix =
    Vector.tabulate(12) { i =>
      val (row, column) = (i / 4, i % 4)
      (0 until 3).map(k => a(row * 4 + k) * b(k * 4 + column)).sum + (if (column == 3) a(row * 4 + 3) else 0.0)
    }

  private def apply(m: Matrix, p: Vector[Double]): Vector[Double] =
    Vector.tabulate(3)(row => m(row * 4) * p(0) + m(row * 4 + 1) * p(1) + m(row * 4 + 2) * p(2) + m(row * 4 + 3))

  private def determinant(m: Matrix): Double =
    m(0) * (m(5) * m(10) - m(6) * m(9)) - m(1) * (m(4) * m(10) - m(6) * m(8)) + m(2) * (m(4) * m(9) - m(5) * m(8))

  private def floats(accessor: Int): Vector[Double] = {
    val json = file.accessors(accessor)
    val view = file.bufferViews(json.bufferView.get)
    val stride = view.byteStride.getOrElse(12)
    Vector.tabulate(json.count * 3)(i => bytes.getFloat((view.byteOffset + json.byteOffset).toInt + i / 3 * stride + i % 3 * 4).toDouble)
  }

  private def whole(accessor: Int): Vector[Int] = {
    val json = file.accessors(accessor)
    val start = (file.bufferViews(json.bufferView.get).byteOffset + json.byteOffset).toInt
    Vector.tabulate(json.count) { i =>
      json.componentType match {
        case 5121 => bytes.get(start + i) & 0xFF
        case 5123 => bytes.getShort(start + 2 * i) & 0xFFFF
        case 5125 => bytes.getInt(start + 4 * i)
      }
    }
  }
}

object PlainGltf {
  /** what the first reader made of the file, in the same order */
  def trianglesOf(model: Model): Vector[PlainTriangle] = {
    val result = mutable.ArrayBuffer.empty[PlainTriangle]
    model.visit { (place, node, part) =>
      val triangles = part.mesh.triangles(lod = 0)
      for (i <- 0 until triangles.size) {
        result += PlainTriangle(node.name, triangles(i).vertices.toVector.map(place(_)).flatMap(p => Vector(p.x, p.y, p.z)))
      }
    }
    result.toVector
  }
}
