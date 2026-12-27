package me.kright.prostor.gltf

import me.kright.prostor.model.*

import scala.collection.immutable.ArraySeq

class GltfMeshesSuite extends GltfSuite {
  /** a box from (0, 0, 0) to (100, 50, 20): four corners a side, and a uv, a normal and a colour that tell the side */
  private val sides = Vector((0, 1), (0, -1), (1, 1), (1, -1), (2, 1), (2, -1))
  private val size = Vector(100.0, 50.0, 20.0)
  private val positions = sides.toArray.flatMap { (axis, sign) =>
    val turn = if (sign > 0) Vector((0, 0), (1, 0), (1, 1), (0, 1)) else Vector((0, 0), (0, 1), (1, 1), (1, 0))
    turn.flatMap { (a, b) =>
      val point = Array(0.0, 0.0, 0.0)
      point(axis) = if (sign > 0) size(axis) else 0.0
      point((axis + 1) % 3) = a * size((axis + 1) % 3)
      point((axis + 2) % 3) = b * size((axis + 2) % 3)
      point
    }
  }
  private val normals = sides.toArray.flatMap((axis, sign) => Array.fill(4)(Array.tabulate(3)(i => if (i == axis) sign.toDouble else 0.0)).flatten)
  private val indices = Array.range(0, 6).flatMap(side => Array(0, 1, 2, 0, 2, 3).map(i => (4 * side + i).toDouble))
  private val soup = indices.toVector.flatMap(vertex => positions.slice(3 * vertex.toInt, 3 * vertex.toInt + 3))

  private val wholeTypes = ComponentType.values.toVector.filter(_ != ComponentType.Float)
  private val scene = """"scene":0,"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}]"""

  private def mesh(builder: GltfBuilder, primitive: String): Mesh =
    model(builder, primitive).root.children(0).parts(0).mesh

  private def model(builder: GltfBuilder, primitive: String): Model =
    read(builder.embedded(s"""$scene,"meshes":[{"primitives":[$primitive]}]"""))

  test("a box in every type of positions and of indices, tight and with a stride, is the same box") {
    for {
      positionType <- ComponentType.values.toVector
      indexType <- Vector(ComponentType.UnsignedByte, ComponentType.UnsignedShort, ComponentType.UnsignedInt)
      stride <- Vector(None, Some(16))
    } {
      val builder = GltfBuilder()
      val position = builder.accessor("VEC3", positionType, positions, stride = stride)
      val normal = builder.accessor("VEC3", ComponentType.Byte, normals.map(_ * 127), normalized = true, stride = Some(4))
      val index = builder.accessor("SCALAR", indexType, indices)
      val box = mesh(builder, s"""{"attributes":{"POSITION":$position,"NORMAL":$normal},"indices":$index}""")

      assert(corners(box) == soup, s"$positionType $indexType $stride")
      assert(!box.indices.wide && !box.hasTangents && box.colors == null)
      for (i <- 0 until 24) {
        assert((box.surface.normal(i).x, box.surface.normal(i).y, box.surface.normal(i).z) == (normals(3 * i), normals(3 * i + 1), normals(3 * i + 2)))
      }
    }
  }

  test("normalized positions end at 1") {
    for (component <- wholeTypes if component != ComponentType.UnsignedInt) {
      val builder = GltfBuilder()
      val position = builder.accessor("VEC3", component, Array(0, 0, 0, component.steps, 0, 0, 0, component.steps, 0), normalized = true)
      assert(corners(mesh(builder, s"""{"attributes":{"POSITION":$position}}""")) == ArraySeq[Double](0, 0, 0, 1, 0, 0, 0, 1, 0))
    }
  }

  test("strips and fans, with and without indices, become separate triangles with the same fronts") {
    val strip = Array[Double](0, 0, 0, 1, 0, 0, 0, 1, 0, 1, 1, 0)
    val fan = Array[Double](0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0)
    for ((mode, points) <- Vector((5, strip), (6, fan)); isIndexed <- Vector(false, true)) {
      val builder = GltfBuilder()
      val backwards = points.grouped(3).toArray.reverse.flatten
      val position = builder.accessor("VEC3", ComponentType.Float, if (isIndexed) backwards else points)
      val index = builder.accessor("SCALAR", ComponentType.UnsignedByte, Array(3, 2, 1, 0))
      val square = mesh(builder, s"""{"mode":$mode,"attributes":{"POSITION":$position}${if (isIndexed) s""","indices":$index""" else ""}}""")
      assert(square.indices.size == 6)
      for (i <- 0 until square.positions.size) {
        assert(square.surface.normal(i).z == 1.0, s"mode $mode, indexed $isIndexed")
      }
      assert(square.triangles(lod = 0).size == 2 && square.box.max.x == 1.0 && square.box.max.y == 1.0)
    }
  }

  test("without normals triangles share no vertices and are flat, tangents are left out, uv and colours follow their vertices") {
    val builder = GltfBuilder()
    // two sides of a roof share an edge
    val position = builder.accessor("VEC3", ComponentType.Float, Array(0, 0, 0, 0, 0, 1, 1, 1, 0, 1, 1, 1, 2, 0, 0, 2, 0, 1))
    val uv = builder.accessor("VEC2", ComponentType.Float, Array.tabulate(12)(_.toDouble))
    val color = builder.accessor("VEC3", ComponentType.UnsignedByte, Array.tabulate(18)(_ * 10.0), normalized = true, stride = Some(4))
    val tangent = builder.accessor("VEC4", ComponentType.Float, Array.fill(24)(1.0))
    val vertices = Array(0, 1, 2, 2, 3, 4)
    val index = builder.accessor("SCALAR", ComponentType.UnsignedShort, vertices.map(_.toDouble))
    val roof = mesh(builder,
      s"""{"attributes":{"POSITION":$position,"TEXCOORD_0":$uv,"COLOR_0":$color,"TANGENT":$tangent},"indices":$index}""")

    assert(roof.positions.size == 6 && !roof.hasTangents)
    val half = Math.sqrt(0.5)
    for (i <- 0 until 6) {
      val normal = roof.surface.normal(i)
      assert(Math.abs(normal.x - (if (i < 3) -half else half)) < 1e-4 && Math.abs(normal.y - half) < 1e-4 && Math.abs(normal.z) < 1e-4)
      assert(roof.surface.u(i) == 2 * vertices(i) && roof.surface.v(i) == 2 * vertices(i) + 1)
      val colors = roof.colors.nn
      assert(colors.color(i) == LinearColor(vertices(i) * 30 / 255.0, (vertices(i) * 30 + 10) / 255.0, (vertices(i) * 30 + 20) / 255.0))
      assert(colors.alpha(i) == 1.0)
    }
  }

  test("tangents come with their sign, colours with their alpha") {
    val builder = GltfBuilder()
    val position = builder.accessor("VEC3", ComponentType.Float, Array(0, 0, 0, 1, 0, 0, 0, 1, 0))
    val normal = builder.accessor("VEC3", ComponentType.Float, Array(0, 0, 1, 0, 0, 1, 0, 0, 1))
    val tangent = builder.accessor("VEC4", ComponentType.Short, Array(32767, 0, 0, -32767, 32767, 0, 0, 32767, 0, 32767, 0, -32767), normalized = true)
    val color = builder.accessor("VEC4", ComponentType.UnsignedShort, Array(0, 0, 0, 65535, 0, 0, 0, 0, 0, 0, 0, 13107), normalized = true)
    val triangle = mesh(builder, s"""{"attributes":{"POSITION":$position,"NORMAL":$normal,"TANGENT":$tangent,"COLOR_0":$color}}""")
    assert(triangle.hasTangents)
    assert(Vector.tabulate(3)(triangle.surface.bitangentSign(_)) == Vector(-1.0, 1.0, -1.0))
    assert(triangle.surface.tangent(0).x == 1.0 && triangle.surface.tangent(2).y == 1.0)
    assert(Vector.tabulate(3)(triangle.colors.nn.alpha(_)) == Vector(1.0, 0.0, 0.2))
  }

  test("one mesh under many nodes is one mesh, its primitives are parts with names of their own") {
    val builder = GltfBuilder()
    val position = builder.accessor("VEC3", ComponentType.Float, Array(0, 0, 0, 1, 0, 0, 0, 1, 0))
    val attributes = s""""attributes":{"POSITION":$position}"""
    val model = read(builder.embedded(
      s""""scenes":[{"nodes":[0,1]}],"nodes":[{"mesh":0},{"mesh":0,"translation":[5,0,0],"scale":[2,2,2]}],""" +
        s""""meshes":[{"name":"pair","primitives":[{$attributes},{$attributes,"mode":5}]}]"""))
    val Seq(first, second) = model.root.children: @unchecked
    assert(first.parts.map(_.mesh.name) == ArraySeq("pair/0", "pair/1"))
    assert(first.parts.lazyZip(second.parts).forall((a, b) => a.mesh eq b.mesh))
    assert(first.parts(0).material eq first.parts(1).material)
  }

  test("primitives that differ only in material are one mesh, others are not") {
    val builder = GltfBuilder()
    val position = builder.accessor("VEC3", ComponentType.Float, Array(0, 0, 0, 1, 0, 0, 0, 1, 0))
    val first = builder.accessor("VEC2", ComponentType.Float, Array(0, 0, 1, 0, 0, 1))
    val second = builder.accessor("VEC2", ComponentType.Float, Array(5, 5, 6, 5, 5, 6))
    val image = builder.view(Array(0x89, 'P', 'N', 'G').map(_.toByte))
    val attributes = s""""attributes":{"POSITION":$position,"TEXCOORD_0":$first,"TEXCOORD_1":$second}"""
    val made = read(builder.embedded(s"""$scene,"meshes":[{"primitives":[{$attributes,"material":0},{$attributes,"material":1},{$attributes,"material":2},
      {$attributes,"material":0,"mode":5}]}],"materials":[{"name":"a"},{"name":"b"},{"normalTexture":{"index":0,"texCoord":1}}],
      "textures":[{"source":0}],"images":[{"bufferView":$image}]"""))
    val parts = made.root.children(0).parts
    assert(parts.map(_.material.name) == ArraySeq("a", "b", "material 2", "a"))
    assert(parts(0).mesh eq parts(1).mesh)
    assert(parts(0).mesh.surface.u(0) == 0 && parts(2).mesh.surface.u(0) == 5)
    assert(parts(3).mesh ne parts(0).mesh)
  }

  test("points, lines, morph targets and primitives without positions are left out with a note") {
    val builder = GltfBuilder()
    val position = builder.accessor("VEC3", ComponentType.Float, Array(0, 0, 0, 1, 0, 0, 0, 1, 0))
    val made = model(builder, s"""{"mode":1,"attributes":{"POSITION":$position}},{"attributes":{}},""" +
      s"""{"attributes":{"POSITION":$position},"targets":[{"POSITION":$position}]}""")
    assert(made.root.children(0).parts.size == 1)
    assert(made.notes == ArraySeq(
      "mesh 0: morph targets left out",
      "mesh 0 / primitive 0: points or lines left out",
      "mesh 0 / primitive 1: left out, it has no POSITION"))
  }
}
