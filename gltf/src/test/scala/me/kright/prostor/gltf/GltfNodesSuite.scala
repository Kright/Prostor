package me.kright.prostor.gltf

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.gltf.json.GltfFile
import me.kright.prostor.model.{LodLimits, MeshUse, Model}

import java.nio.charset.StandardCharsets.UTF_8
import scala.collection.immutable.ArraySeq
import scala.collection.mutable
import scala.util.Random

class GltfNodesSuite extends GltfSuite {
  private def triangle(): GltfBuilder = {
    val builder = GltfBuilder()
    builder.accessor("VEC3", ComponentType.Float, Array(0.1, 0.2, 0.3, 1, 0, 0, 0, 1, 0.5))
    builder.accessor("VEC3", ComponentType.Float, Array(0, 0, 1, 0, 0.6, 0.8, 0.6, 0, 0.8))
    builder
  }

  private val mesh = """"meshes":[{"primitives":[{"attributes":{"POSITION":0,"NORMAL":1}}]}]"""

  private def tree(nodes: String, roots: String = "0", builder: GltfBuilder = triangle()): Model =
    read(builder.embedded(s""""scenes":[{"nodes":[$roots]}],"nodes":[$nodes],$mesh"""))

  private def assertNear(first: Vector[PlainTriangle], second: Vector[PlainTriangle], relativeError: Double): Unit = {
    assert(first.map(_.node) == second.map(_.node))
    val size = second.flatMap(_.corners).map(Math.abs(_)).max
    val error = first.lazyZip(second).map(_.distanceTo(_)).max
    assert(error <= relativeError * size, s"an error of $error for a size of $size")
  }

  test("random trees with mirrors, uneven scales, shears and matrices: each corner is where the numbers of the file put it, fronts are fronts") {
    val random = Random(42)
    for (round <- 0 until 100) {
      val builder = triangle()
      val nodes = mutable.ArrayBuffer.empty[String]
      def add(depth: Int): Int = {
        val children = if (depth == 0) Vector.empty else Vector.fill(random.between(1, 4))(add(depth - 1))
        def numbers(count: Int, next: => Double) = Vector.fill(count)(next).mkString("[", ",", "]")
        def scale() = Math.exp(random.nextGaussian() * 0.4) * (if (random.nextInt(3) == 0) -1 else 1)
        val place =
          if (random.nextInt(3) == 0) {
            s""""matrix":[${Vector.fill(4)(Vector.fill(3)(random.nextGaussian())).zipWithIndex.map((c, i) => c.mkString("", ",", if (i == 3) ",1" else ",0")).mkString(",")}]"""
          } else {
            s""""translation":${numbers(3, random.nextGaussian())},"rotation":${numbers(4, random.nextGaussian())},"scale":${numbers(3, scale())}"""
          }
        nodes += s"""{"name":"${nodes.size}","mesh":0,$place,"children":${children.mkString("[", ",", "]")}}"""
        nodes.size - 1
      }
      val root = add(depth = 3)
      val rest = s""""scenes":[{"nodes":[$root]}],"nodes":[${nodes.mkString(",")}],$mesh"""
      val file = GltfJson.parse[GltfFile](builder.json(rest).getBytes(UTF_8), GltfPlace("test"))
      assertNear(PlainGltf.trianglesOf(read(builder.embedded(rest))), PlainGltf(file, builder.buffer.toByteArray).triangles, relativeError = 1e-5)
    }
  }

  test("a rotation about y by a right angle takes x to -z, and is what a program reads from the place of the node") {
    val node = tree("""{"mesh":0,"rotation":[0,0.70710678118654752,0,0.70710678118654752]}""").root.children(0)
    val turned = node.place(Pga3dPoint(1, 0, 0))
    assert(Math.abs(turned.x) < 1e-12 && Math.abs(turned.y) < 1e-12 && Math.abs(turned.z + 1) < 1e-12)
  }

  test("nodes that differ by the noise of an exporter share the mesh") {
    val roots = tree("""{"mesh":0},{"mesh":0,"scale":[1.00000024,1,0.99999994]}""", roots = "0,1").root.children
    assert(roots(0).parts(0).mesh eq roots(1).parts(0).mesh)
  }

  test("the root is named after the file; a scene is chosen by its number, else the first, else all nodes without a parent; others are in a note") {
    val nodes = """"nodes":[{"name":"a","children":[1]},{"name":"b"},{"name":"c"}]"""
    def names(rest: String) = {
      val model = read(GltfBuilder().json(s"$nodes$rest"))
      assert(model.root.name == "test.gltf")
      (model.root.children.map(_.name), model.notes)
    }
    assert(names(""","scene":1,"scenes":[{"nodes":[0]},{"nodes":[2]},{"name":"spare"}]""") ==
      (ArraySeq("c"), ArraySeq("left out: scene 0, scene 2 'spare'")))
    assert(names(""","scenes":[{"nodes":[0]},{"nodes":[2]}]""") == (ArraySeq("a"), ArraySeq("left out: scene 1")))
    assert(names("") == (ArraySeq("a", "c"), ArraySeq.empty[String]))
  }

  test("a node without a name is called by its number, and what hangs on a scale of 0 is left out with a note") {
    val model = tree("""{"children":[1,3]},{"scale":[1,0,1],"children":[2]},{"mesh":0},{"matrix":[0,0,0,0,0,1,0,0,0,0,1,0,0,0,0,1],"name":"flat"}""")
    assert(model.node("node 0").children.isEmpty)
    assert(model.notes == ArraySeq(
      "node 1: left out with its children, its scale is 0", "node 3 'flat': left out with its children, its scale is 0"))
  }

  test("prostor_lods and prostor_lod_error limit the versions of the parts of a node, and what is no such number is a note") {
    val model = tree("""{"mesh":0,"extras":{"prostor_lods":1}},{"mesh":0,"extras":{"prostor_lod_error":0.02,"prostor_lods":3.0}},{"mesh":0,"extras":{"prostor_lods":0,"prostor_lod_error":"far"}}""", roots = "0,1,2")
    assert(model.root.children.map(_.parts(0).limits) == ArraySeq(LodLimits(most = 1), LodLimits(most = 3, error = 0.02), LodLimits.none))
    assert(model.notes == ArraySeq("node 2: prostor_lods is not a whole number from 1 on: it is left out",
      "node 2: prostor_lod_error is not a number of metres, 0 or more: it is left out"))
  }

  test("prostor_use marks the parts of a node, not those of its children; another word is a note") {
    val model = tree("""{"mesh":0,"extras":{"prostor_use":"collision"},"children":[1,2]},{"mesh":0},{"mesh":0,"extras":{"prostor_use":"sound"}}""")
    val node = model.root.children(0)
    assert(node.parts(0).use == MeshUse.Collision)
    assert(node.children.map(_.parts(0).use) == ArraySeq(MeshUse.Drawn, MeshUse.Drawn))
    assert(model.notes == ArraySeq("node 2: prostor_use is 'sound', not 'collision' or 'acoustic': it is drawn"))
    assert(tree("""{"mesh":0,"extras":{"prostor_use":"acoustic"}}""").root.children(0).parts(0).use == MeshUse.Acoustic)
  }

  test("a skin, cameras, animations and unknown extensions are left out with notes") {
    val model = read(triangle().embedded(s""""scenes":[{"nodes":[0]}],"nodes":[{"mesh":0,"skin":0}],$mesh,"animations":[{},{}],"cameras":[{}],""" +
      """"extensionsUsed":["KHR_xmp","KHR_texture_transform"]"""))
    assert(model.notes == ArraySeq("node 0: its skin left out, the mesh stands as its vertices lie", "2 animations left out", "1 cameras left out",
      "KHR_xmp ignored"))
  }

  private val instancing = """"extensions":{"EXT_mesh_gpu_instancing":{"attributes":{"TRANSLATION":2,"ROTATION":3,"SCALE":4}}}"""

  /** scales, three for each copy; turns and places are random */
  private def copiesOf(node: String, scales: Array[Double]): (model: Model, expected: Vector[PlainTriangle]) = {
    val random = Random(42)
    val count = scales.length / 3
    val translations = Array.fill(count * 3)(random.between(-9, 9).toDouble)
    val rotations = Array.fill(count)(Vector(1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1).map(_.toDouble).grouped(4).toVector(random.nextInt(4))).flatten
    val builder = triangle()
    builder.accessor("VEC3", ComponentType.Float, translations)
    builder.accessor("VEC4", ComponentType.Float, rotations)
    builder.accessor("VEC3", ComponentType.Float, scales)

    val asNodes = Vector.tabulate(count) { i =>
      def slice(all: Array[Double], width: Int) = all.slice(i * width, i * width + width).mkString("[", ",", "]")
      s"""{"name":"n","mesh":0,"translation":${slice(translations, 3)},"rotation":${slice(rotations, 4)},"scale":${slice(scales, 3)}}"""
    }
    val plain = s""""scenes":[{"nodes":[0]}],"nodes":[{$node,"children":[${(1 to count).mkString(",")}]},${asNodes.mkString(",")}],$mesh"""
    val file = GltfJson.parse[GltfFile](builder.json(plain).getBytes(UTF_8), GltfPlace("test"))
    (model = tree(s"""{"name":"n","mesh":0,$node,$instancing}""", builder = builder), expected = PlainGltf(file, builder.buffer.toByteArray).triangles)
  }

  private def assertSameSet(model: Model, expected: Vector[PlainTriangle]): Unit = {
    val made = PlainGltf.trianglesOf(model)
    assert(made.size == expected.size)
    for (triangle <- expected) {
      assert(made.map(_.distanceTo(triangle)).min < 1e-4)
    }
  }

  test("copies stand where the same nodes would; mirrored ones share one mirrored mesh in a child of the node") {
    val scales = Array[Double](1, 1, 1, 2, 2, 2, -1, 1, 1, 3, -3, 3, -2, -2, -2, 1, -1, -1)
    val (model, expected) = copiesOf(""""translation":[1,2,3],"rotation":[0.1,0.2,0.3,0.9],"scale":[2,2,2]""", scales)
    val node = model.root.children(0)
    assert(node.copies.nn.size == 3 && node.children.map(_.name) == ArraySeq("n mirrored") && node.children(0).copies.nn.size == 3)
    assert(model.notes.isEmpty)
    assertSameSet(model, expected)
  }

  test("copies under a mirrored node are all mirrored, and stand right") {
    val (model, expected) = copiesOf(""""translation":[1,2,3],"rotation":[0.1,0.2,0.3,0.9],"scale":[2,-2,2]""", Array[Double](1, 1, 1, 2, 2, 2))
    val node = model.root.children(0)
    assert(node.copies == null && node.parts.isEmpty && node.children(0).copies.nn.size == 2)
    assertSameSet(model, expected)
  }

  test("copies with an uneven scale take the mean one, those of scale 0 are left out, both with a note") {
    val (model, _) = copiesOf(""""translation":[1,2,3]""", Array[Double](1, 1, 8, 1, 0, 1, 1, 1, 1))
    val copies = model.root.children(0).copies.nn
    assert(copies.size == 2 && Math.abs(copies(0).scale - 2) < 1e-12 && copies(1).scale == 1.0)
    assert(model.notes == ArraySeq(
      "node 0 'n' / EXT_mesh_gpu_instancing: 1 of 3 copies left out, their scale is 0",
      "node 0 'n' / EXT_mesh_gpu_instancing: 1 of 3 copies have a scale that is not uniform, the mean one is taken"))
  }
}
