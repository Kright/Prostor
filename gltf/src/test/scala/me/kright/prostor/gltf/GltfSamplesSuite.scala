package me.kright.prostor.gltf

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.gltf.json.GltfFile
import me.kright.prostor.model.*

import java.lang.foreign.MemorySegment
import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Files of others: three lie beside the tests, `tools/models` fetches the rest; without it the tests that need them are cancelled. */
class GltfSamplesSuite extends GltfSuite {
  private def ours(name: String): Path = Path.of(s"src/test/resources/khronos/$name.glb")

  private def fetched(path: String): Path = {
    val file = Path.of("../.tools/models").resolve(path)
    if (!Files.exists(file)) cancel(s"there is no $file, run tools/models")
    file
  }

  private def materials(model: Model): Map[String, Material] = {
    val result = mutable.HashMap.empty[String, Material]
    model.visit((_, _, part) => result(part.material.name) = part.material)
    result.toMap
  }

  private def plain(path: Path): PlainGltf = {
    val bytes = Files.readAllBytes(path)
    val place = GltfPlace(path.toString)
    val container = GltfContainer.split(MemorySegment.ofArray(bytes), place)
    val file = GltfJson.parse[GltfFile](container.json, place)
    val binary = container.binary.getOrElse(MemorySegment.ofArray(Files.readAllBytes(path.resolveSibling(file.buffers(0).uri.get))))
    PlainGltf(file, binary.toArray(java.lang.foreign.ValueLayout.JAVA_BYTE))
  }

  private def assertSameTriangles(path: Path): Unit = {
    val made = PlainGltf.trianglesOf(GltfReader.read(path))
    val expected = plain(path).triangles
    assert(made.map(_.node) == expected.map(_.node))
    val size = expected.iterator.flatMap(_.corners).map(Math.abs(_)).max
    val error = made.lazyZip(expected).map(_.distanceTo(_)).max
    assert(error < 1e-6 * size, s"an error of $error for a size of $size")
  }

  test("SimpleInstancing: 125 copies from (0, 0, 0) of scale 1 to (10, 10, 10) of scale 2, most of them uneven") {
    val model = GltfReader.read(ours("SimpleInstancing"))
    val node = model.root.children(0)
    val copies = node.copies.nn
    assert(copies.size == 125 && node.children.isEmpty)
    assert(model.notes == ArraySeq("node 0 / EXT_mesh_gpu_instancing: 120 of 125 copies have a scale that is not uniform, the mean one is taken"))
    assert(node.parts(0).mesh.triangles(lod = 0).size == 12)

    val first = copies(0).toMatrix
    assert((0 until 4).forall(i => (0 until 4).forall(j => Math.abs(first(i, j) - (if (i == j) 1 else 0)) < 1e-9)))
    // the quaternion (0.5, 0.5, 0.5, 0.5) takes x to y, y to z and z to x
    val last = copies(124).toMatrix
    val expected = Vector(Vector(0, 0, 2, 10), Vector(2, 0, 0, 10), Vector(0, 2, 0, 10))
    assert(expected.indices.forall(i => (0 until 4).forall(j => Math.abs(last(i, j) - expected(i)(j)) < 1e-6)))
  }

  test("BoxVertexColors: the colour of a vertex is its place") {
    val mesh = GltfReader.read(ours("BoxVertexColors")).root.children(0).parts(0).mesh
    val colors = mesh.colors.nn
    assert(mesh.positions.size == 24 && mesh.indices.size == 36)
    for (i <- 0 until 24) {
      assert(colors.color(i) == LinearColor(mesh.positions.x(i), mesh.positions.y(i), mesh.positions.z(i)) && colors.alpha(i) == 1.0)
    }
  }

  test("MetalRoughSpheresNoTextures: 98 materials on one sphere, a row for each metallic, a column for each roughness") {
    val path = ours("MetalRoughSpheresNoTextures")
    val model = GltfReader.read(path)
    val spheres = mutable.HashSet.empty[Mesh]
    model.visit((_, _, part) => if (part.material.name.startsWith("mat_")) spheres += part.mesh)
    assert(spheres.size == 1)
    val made = materials(model)
    assert(made.keySet.count(_.startsWith("mat_")) == 98)
    for (i <- 0 until 98) {
      val material = made(s"mat_$i")
      assert(Math.abs(material.metallic - i % 49 / 7 / 6.0) < 1e-6 && Math.abs(material.roughness - i % 7 / 6.0) < 1e-6)
      assert(material.doubleSided && Math.abs(material.baseColor.b - (if (i < 49) 0.6038 else 0.0123)) < 1e-4)
    }
    assertSameTriangles(path)
  }

  for (path <- Vector("OrientationTest/OrientationTest.glb", "NegativeScaleTest/NegativeScaleTest.glb", "Lantern/Lantern.glb",
    "TextureTransformTest/TextureTransformTest.gltf", "TransmissionTest/TransmissionTest.glb", "ToyCar/ToyCar.glb", "FlightHelmet/FlightHelmet.gltf",
    "NormalTangentTest/NormalTangentTest.glb", "AlphaBlendModeTest/AlphaBlendModeTest.glb")) {
    test(s"$path: triangles are where the second reader puts them") {
      assertSameTriangles(fetched(path))
    }
  }

  test("NegativeScaleTest: fronts agree with normals, under mirrored nodes too") {
    val model = GltfReader.read(fetched("NegativeScaleTest/NegativeScaleTest.glb"))
    model.visit { (_, node, part) =>
      val mesh = part.mesh
      val triangles = mesh.triangles(lod = 0)
      for (i <- 0 until triangles.size) {
        val front = Pga3dVector.crossRightHanded(triangles(i).ab, triangles(i).ac)
        val normal = mesh.surface.normal(mesh.indices(3 * i))
        assert(front.x * normal.x + front.y * normal.y + front.z * normal.z >= 0, s"${node.name}, triangle $i")
      }
    }
  }

  test("TextureTransformTest: where the file has its mark 'correct', the tip of the arrow is seen") {
    val path = fetched("TextureTransformTest/TextureTransformTest.gltf")
    val model = GltfReader.read(path)
    // in the picture, by the mark that is right without any transform
    val tip = Uv(0.7778, 0.7778)
    for (name <- Vector("Rotation", "Scale", "All")) {
      val mark = model.node(s"$name - Correct").place.pose.origin
      val seen = model.node(name).parts(0).material.uv(Uv(mark.x + 0.5, 0.5 - mark.y))
      assert(Math.abs(seen.u - tip.u) < 0.06 && Math.abs(seen.v - tip.v) < 0.06, s"$name: $seen")
    }
  }

  test("ToyCar: glass, one image for occlusion and surface, a scale of uv, ignored coats") {
    val model = GltfReader.read(fetched("ToyCar/ToyCar.glb"))
    val made = materials(model)
    assert(made("Glass").transmission == 1.0 && made("Glass").baseColor == LinearColor(0.3, 0.8, 0.3) && made("Glass").roughness == 0.0)
    assert(made("ToyCar").occlusionMap.nn.eq(made("ToyCar").surfaceMap.nn) && made("ToyCar").emission == LinearColor.white)
    assert(made("Fabric").uv == UvTransform(scale = Uv(3, 3)) && made("Fabric").baseColor == LinearColor(0.15, 0.15, 0.15))
    assert(Math.abs(model.node("ToyCar").place.scale - 1e-4) < 1e-12)
    assert(model.notes == ArraySeq(
      "material 0 'ToyCar': KHR_materials_clearcoat ignored",
      "material 1 'Fabric' / occlusionTexture: its KHR_texture_transform ignored, that of the maps before it is taken",
      "material 1 'Fabric': KHR_materials_sheen ignored",
      "8 cameras left out"))
  }

  test("AlphaBlendModeTest: every state") {
    val made = materials(GltfReader.read(fetched("AlphaBlendModeTest/AlphaBlendModeTest.glb"))).view.mapValues(_.state).toMap
    assert(made("MatOpaque") == MaterialState.Opaque && made("MatBlend") == MaterialState.Blended)
    assert(made("MatCutoff25") == MaterialState.CutOut(0.25) && made("MatCutoff75") == MaterialState.CutOut(0.75))
    assert(made("MatCutoffDefault") == MaterialState.CutOut(0.5))
  }

  test("TransmissionTest: a factor is taken, with a texture it is ignored") {
    val model = GltfReader.read(fetched("TransmissionTest/TransmissionTest.glb"))
    val made = materials(model)
    assert(made("YellowTrans").transmission == 1.0 && made("GreenMask").transmission == 1.0 && made("RedTransTexture").transmission == 0.0)
    assert(made("GreenMask").state == MaterialState.CutOut(0.5))
    assert(model.notes.contains("material 1 'RedTransTexture': KHR_materials_transmission ignored: it has a transmissionTexture"))
    assert(model.notes.contains("KHR_xmp ignored"))
  }

  test("NormalTangentMirrorTest: tangents of both signs, perpendicular to their normals") {
    val mesh = GltfReader.read(fetched("NormalTangentMirrorTest/NormalTangentMirrorTest.glb")).root.children(0).parts(0).mesh
    assert(mesh.hasTangents && mesh.positions.size == 2770 && mesh.indices.size == 15720)
    val signs = (0 until 2770).map(mesh.surface.bitangentSign)
    assert(signs.contains(1.0) && signs.contains(-1.0))
    for (i <- 0 until 2770) {
      val normal = mesh.surface.normal(i)
      val tangent = mesh.surface.tangent(i)
      assert(Math.abs(normal.x * tangent.x + normal.y * tangent.y + normal.z * tangent.z) < 0.01)
    }
  }

  test("coast_rocks_02, the dense one: 1 260 423 triangles, 50 m across") {
    val model = GltfReader.read(fetched("coast_rocks_02/coast_rocks_02.gltf"))
    val part = model.root.children(0).parts(0)
    assert(part.mesh.positions.size == 648_187 && part.mesh.indices.size == 3 * 1_260_423 && part.mesh.indices.wide)
    assert(Math.abs(part.mesh.box.max.z - part.mesh.box.min.z - 49.465) < 0.001)
    assert(part.material.surfaceMap != null && part.material.normalMap != null && part.material.metallic == 0.0)
    assert(model.notes.isEmpty)
  }

  test("island_tree_01: three materials, one of them moves its uv") {
    val model = GltfReader.read(fetched("island_tree_01/island_tree_01.gltf"))
    val branches = materials(model)("island_tree_01_branches")
    assert(branches.uv == UvTransform(Uv(0, -2.4000000953674316), 0, Uv(15, 3.4000000953674316)) && branches.normalScale == 0.5 && branches.specular == 0.4100000262260437)
    assert(materials(model)("island_tree_01_leaves").state == MaterialState.Blended)
    assert(model.notes == ArraySeq("material 2 'island_tree_01_branches': KHR_materials_ior ignored"))
  }
}
