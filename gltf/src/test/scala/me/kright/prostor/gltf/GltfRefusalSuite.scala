package me.kright.prostor.gltf

import java.nio.charset.StandardCharsets.UTF_8

class GltfRefusalSuite extends GltfSuite {
  private val scene = """"scenes":[{"nodes":[0]}],"nodes":[{"mesh":0,"name":"wheel_fl"}]"""
  private val mesh = """"meshes":[{"primitives":[{"attributes":{"POSITION":0}}]}]"""
  private val atPrimitive = "test.gltf: node 0 'wheel_fl' / mesh 0 / primitive 0"

  private def triangle(): GltfBuilder = {
    val builder = GltfBuilder()
    builder.accessor("VEC3", ComponentType.Float, Array(0, 0, 0, 1, 0, 0, 0, 1, 0))
    builder
  }

  private def ofPrimitive(builder: GltfBuilder, fields: String): String =
    refusal(builder.embedded(s"""$scene,"meshes":[{"primitives":[{$fields}]}]"""))

  private def ofNodes(nodes: String, roots: String = "0"): String =
    refusal(GltfBuilder().json(s""""scenes":[{"nodes":[$roots]}],"nodes":[$nodes]""").getBytes(UTF_8))

  private def ofMaterial(material: String, rest: String = ""): String =
    refusal(triangle().embedded(s"""$scene,"meshes":[{"primitives":[{"attributes":{"POSITION":0},"material":0}]}],"materials":[$material]$rest"""))

  test("an accessor that leaves its buffer view, a view that leaves its buffer, a buffer shorter than it says") {
    val long = triangle()
    long.declare(""""bufferView":0,"componentType":5126,"count":4,"type":"VEC3"""")
    assert(ofPrimitive(long, """"attributes":{"POSITION":1}""") == s"$atPrimitive / POSITION: accessor 1 ends at byte 48, its buffer view has 36")

    val views = triangle()
    views.views += """{"buffer":0,"byteOffset":8,"byteLength":36}"""
    views.declare(""""bufferView":1,"componentType":5126,"count":3,"type":"VEC3"""")
    assert(ofPrimitive(views, """"attributes":{"POSITION":1}""") == s"$atPrimitive / POSITION: buffer view 1 ends at byte 44, its buffer 0 has 36")

    val far = triangle()
    far.declare(s""""bufferView":0,"byteOffset":${1L << 53},"componentType":5126,"count":3,"type":"VEC3"""")
    assert(ofPrimitive(far, """"attributes":{"POSITION":1}""") ==
      s"$atPrimitive / POSITION: accessor 1 ends at byte 9007199254741028, its buffer view has 36")

    assertRefused("""{"asset":{"version":"2.0"},"buffers":[{"byteLength":9,"uri":"data:;base64,AQID"}],"bufferViews":[{"buffer":0,"byteLength":9}],""" +
      s""""accessors":[{"bufferView":0,"componentType":5126,"count":3,"type":"VEC3"}],$scene,$mesh}""",
      s"$atPrimitive / POSITION / buffer 0: its length is 9, there are 3 bytes")
  }

  test("accessors of a wrong type, count, component, stride or number") {
    val builder = triangle()
    builder.declare(""""bufferView":0,"componentType":5126,"count":4,"type":"VEC2"""")
    builder.declare(""""bufferView":0,"componentType":5126,"count":0,"type":"VEC3"""")
    builder.declare(""""bufferView":0,"componentType":5130,"count":3,"type":"VEC3"""")
    builder.accessor("VEC3", ComponentType.Float, Array(0, 0, 0, 1, Double.NaN, 0, 0, 1, 0))
    builder.accessor("VEC3", ComponentType.UnsignedByte, Array.fill(9)(0.0), stride = Some(2))
    builder.accessor("VEC3", ComponentType.Float, Array.fill(6)(0.0))
    def positions(accessor: Int) = ofPrimitive(builder, s""""attributes":{"POSITION":$accessor}""")
    assert(positions(1) == s"$atPrimitive / POSITION: accessor 1 is VEC2, not VEC3")
    assert(positions(2) == s"$atPrimitive / POSITION: accessor 2 has 0 elements")
    assert(positions(3) == s"$atPrimitive / POSITION: there is no component type 5130")
    assert(positions(4) == s"$atPrimitive / POSITION: accessor 4, element 1 is NaN")
    assert(positions(5) == s"$atPrimitive / POSITION: accessor 5 has elements of 3 bytes, the stride of its buffer view is 2")
    assert(positions(77) == s"$atPrimitive / POSITION: there is no accessor 77, the file has 7")
    assert(ofPrimitive(builder, """"attributes":{"POSITION":0,"NORMAL":6}""") ==
      s"$atPrimitive / NORMAL: accessor 6 has 2 elements, POSITION has 3")
  }

  test("a sparse accessor that replaces what is not there") {
    val builder = triangle()
    val indices = builder.view(Array[Byte](9))
    val values = builder.view(new Array[Byte](12))
    def sparse(indexType: Int) = builder.declare(s""""componentType":5126,"count":3,"type":"VEC3","sparse":{"count":1,""" +
      s""""indices":{"bufferView":$indices,"componentType":$indexType},"values":{"bufferView":$values}}""")
    assert(ofPrimitive(builder, s""""attributes":{"POSITION":${sparse(5121)}}""") == s"$atPrimitive / POSITION: accessor 1 replaces element 9 of 3")
    assert(ofPrimitive(builder, s""""attributes":{"POSITION":${sparse(5120)}}""") ==
      s"$atPrimitive / POSITION: accessor 2, sparse indices are of type Byte")
  }

  test("indices past the vertices, of a wrong type, not three a triangle; an unknown mode") {
    val builder = triangle()
    builder.accessor("SCALAR", ComponentType.UnsignedShort, Array(0, 1, 3))
    builder.accessor("SCALAR", ComponentType.Float, Array(0, 1, 2))
    builder.accessor("SCALAR", ComponentType.UnsignedByte, Array(0, 1, 2, 0))
    builder.accessor("SCALAR", ComponentType.UnsignedInt, Array(0, 1, 4294967295.0))
    builder.accessor("VEC3", ComponentType.Float, Array.fill(9)(1.0))
    def indices(accessor: Int, rest: String = "") = ofPrimitive(builder, s""""attributes":{"POSITION":0$rest},"indices":$accessor""")
    assert(indices(1) == s"$atPrimitive: index 2 is 3, there are 3 vertices")
    assert(indices(1, rest = ""","NORMAL":5""") == s"$atPrimitive: index 2 is 3, there are 3 vertices")
    assert(indices(2) == s"$atPrimitive: accessor 2, the indices, is of type Float")
    assert(indices(3) == s"$atPrimitive: 4 vertices do not make triangles, mode Separate")
    assert(indices(4) == s"$atPrimitive: index 2 is 4294967295, there are 3 vertices")
    assert(ofPrimitive(builder, """"attributes":{"POSITION":0},"mode":7""") == s"$atPrimitive: there is no mode 7")
  }

  test("indices that are normalized") {
    val builder = triangle()
    builder.accessor("SCALAR", ComponentType.UnsignedShort, Array(0, 1, 2), normalized = true)
    assert(ofPrimitive(builder, """"attributes":{"POSITION":0},"indices":1""") == s"$atPrimitive: accessor 1, the indices, is normalized")
  }

  test("references to nothing") {
    assert(ofNodes("{}", roots = "3") == "test.gltf: scene 0: there is no node 3, the file has 1")
    assert(ofNodes("""{"mesh":2}""") == "test.gltf: node 0: there is no mesh 2, the file has 0")
    assertRefused("""{"asset":{"version":"2.0"},"scene":4,"scenes":[{}]}""", "test.gltf: there is no scene 4, the file has 1")
    assert(ofMaterial("""{"normalTexture":{"index":0}}""") == "test.gltf: material 0 / normalTexture: there is no texture 0, the file has 0")
    assert(ofMaterial("""{"normalTexture":{"index":0}}""", ""","textures":[{"source":0}],"images":[{"uri":"../a.png"}]""") ==
      "test.gltf: material 0 / normalTexture / texture 0 / image 0: the URI '../a.png' leaves the folder of the file")
  }

  test("a node with two parents, a cycle, a tree too deep") {
    assert(ofNodes("""{"children":[1,2]},{"children":[3]},{"name":"b","children":[3]},{"name":"c"}""") ==
      "test.gltf: node 3 'c': it is a child of node 1 and of node 2 'b': a cycle, or two parents")
    assert(ofNodes("""{"children":[1]},{"children":[0]}""") ==
      "test.gltf: node 0: it is a child of scene 0 and of node 1: a cycle, or two parents")
    assertRefused("""{"asset":{"version":"2.0"},"nodes":[{"children":[1]},{"children":[0]}]}""",
      "test.gltf: every node has a parent, so there is a cycle")

    def chain(length: Int) = (1 to length).map(i => if (i < length) s"""{"children":[$i]}""" else "{}").mkString(",")
    assert(ofNodes(chain(257)) == "test.gltf: node 256: the tree is deeper than 256 nodes")
    val deepest = read(GltfBuilder().json(s""""scenes":[{"nodes":[0]}],"nodes":[${chain(256)}]"""))
    assert(deepest.node("node 255").children.isEmpty)
  }

  test("numbers of a node that are too few, not finite or make no transform") {
    assert(ofNodes("""{"translation":[1,2]}""") == "test.gltf: node 0: its translation has 2 numbers, not 3")
    assert(ofNodes("""{"scale":[1,1e999,1]}""") == "test.gltf: node 0: its scale is Infinity")
    assert(ofNodes("""{"rotation":[0,0,0,0]}""") == "test.gltf: node 0: the rotation (0.0, 0.0, 0.0, 0.0) is no quaternion of a rotation")
    assert(ofNodes("""{"matrix":[1,0,0,0, 0,1,0,0, 0,0,1,5, 0,0,0,1]}""") == "test.gltf: node 0: the last row of its matrix is 0.0 0.0 5.0 1.0, not 0 0 0 1")
    assert(ofNodes("""{"scale":[1e-200,1e-200,1]}""") ==
      "test.gltf: node 0: the transform of a node flattens it or is not finite: its determinant is 0.0")
    assert(ofNodes("""{"scale":[1e90,1e90,1e90],"children":[1]},{"translation":[1e300,1e300,1e300],"scale":[1e90,1,1e-90],"children":[2]},""" +
      """{"translation":[1e300,0,0]}""").startsWith("test.gltf: node "))
  }

  test("materials with a wrong number of numbers, an unknown state, a slot that is no name") {
    assert(ofMaterial("""{"name":"m","emissiveFactor":[1]}""") == "test.gltf: material 0 'm': emissiveFactor has 1 numbers, not 3")
    assert(ofMaterial("""{"alphaMode":"HALF"}""") == "test.gltf: material 0: alphaMode is 'HALF', not OPAQUE, MASK or BLEND")
    assert(ofMaterial("""{"extras":{"prostor_material":7}}""") == "test.gltf: material 0: prostor_material of its extras is not a string")
    assert(ofMaterial("""{"pbrMetallicRoughness":{"metallicFactor":-1e999}}""") == "test.gltf: material 0: metallicFactor is -Infinity")
    assert(ofMaterial("""{"extras":{"prostor_material":"x","wetness":1e999}}""") == "test.gltf: material 0: wetness is Infinity")
    assert(ofMaterial("""{"emissiveFactor":[1e200,0,0],"extensions":{"KHR_materials_emissive_strength":{"emissiveStrength":1e200}}}""") ==
      "test.gltf: material 0: the emission is Infinity")
    assert(ofMaterial("""{"extensions":{"KHR_materials_transmission":{"transmissionFactor":"much"}}}""")
      .startsWith("test.gltf: material 0 / KHR_materials_transmission: the JSON: illegal number"))
  }

  test("images that are neither PNG nor JPEG, samplers that do not exist") {
    val texture = """{"normalTexture":{"index":0}}"""
    assert(ofMaterial(texture, ""","textures":[{"source":0}],"images":[{"name":"i","uri":"data:;base64,UklGRg=="}]""") ==
      "test.gltf: material 0 / normalTexture / texture 0 / image 0 'i': it is neither PNG, JPEG nor DDS")
    assert(ofMaterial(texture, ""","textures":[{"source":0}],"images":[{}]""") ==
      "test.gltf: material 0 / normalTexture / texture 0 / image 0: it needs either a URI or a buffer view")
    assert(ofMaterial(texture, ""","textures":[{"source":0,"sampler":0}],"samplers":[{"wrapS":5}],"images":[{"uri":"data:;base64,/9j/"}]""") ==
      "test.gltf: material 0 / normalTexture / texture 0: there is no wrapping mode 5")
  }

  test("copies with no attributes or of different numbers") {
    def ofCopies(attributes: String) = refusal(triangle().embedded(
      s""""scenes":[{"nodes":[0]}],"nodes":[{"mesh":0,"extensions":{"EXT_mesh_gpu_instancing":{"attributes":{$attributes}}}}],$mesh"""))
    assert(ofCopies("") == "test.gltf: node 0 / EXT_mesh_gpu_instancing: it has none of TRANSLATION, ROTATION and SCALE")
    assert(ofCopies(""""ROTATION":0""") == "test.gltf: node 0 / EXT_mesh_gpu_instancing / ROTATION: accessor 0 is VEC3, not VEC4")
  }

  test("extensions that are required and not read; compressed files are told the way out") {
    def required(names: String) = refusal(GltfBuilder().json(s""""extensionsRequired":[$names]""").getBytes(UTF_8))
    assert(required(""""KHR_draco_mesh_compression","KHR_texture_basisu","KHR_mesh_quantization"""") ==
      "test.gltf: it needs KHR_draco_mesh_compression, KHR_texture_basisu, which is not read: write it again with gltf-transform, without compression")
    assert(required(""""KHR_lights_punctual"""") == "test.gltf: it needs KHR_lights_punctual, which is not read")
    val known = Vector("KHR_mesh_quantization", "KHR_texture_transform", "KHR_materials_emissive_strength", "KHR_materials_transmission", "KHR_materials_specular",
      "KHR_materials_diffuse_transmission", "MSFT_texture_dds", "EXT_mesh_gpu_instancing")
    assert(read(GltfBuilder().json(known.mkString(""""extensionsRequired":["""", "\",\"", "\"]"))).notes.isEmpty)
  }

  test("another version, JSON that is broken, null where an object must be, a container cut short, no file") {
    assertRefused("""{"asset":{"version":"1.0"}}""", "test.gltf: it is of glTF 1.0, not 2.0")
    assertRefused("""{"asset":{"version":"2.1","minVersion":"2.1"}}""", "test.gltf: it needs glTF 2.1, not 2.0")
    for (broken <- Vector("", "null", "{", "[]", "{}", """{"asset":null}""", """{"asset":{"version":"2.0"},"nodes":[null]}""", """{"asset":5}""", "[" * 5_000_000, """{"asset":{"version":"2.0"},"nodes":[{"extras":""" + "[" * 5_000_000)) {
      assert(refusal(broken.getBytes(UTF_8)).startsWith("test.gltf: the JSON: "), broken.take(40))
    }

    val whole = triangle().glb(s"$scene,$mesh")
    assert(read(whole).root.children.size == 1)
    for (length <- 4 until whole.length) {
      assert(refusal(whole.take(length)).startsWith("test.gltf: the file "))
    }
    val absent = directory.resolve("absent.glb")
    assert(intercept[me.kright.prostor.model.ModelException](GltfReader.read(absent)).getMessage == s"absent.glb: there is no file '$absent'")
  }

  test("bombs: a small file that asks for more than maxBytes is refused before the memory is taken") {
    val huge = """"componentType":5126,"count":2000000000,"type":"VEC3""""
    val zeros = triangle()
    zeros.declare(huge)
    assert(ofPrimitive(zeros, """"attributes":{"POSITION":1}""").matches(
      """test\.gltf: node 0 'wheel_fl' / mesh 0 / primitive 0 / POSITION: 24000000000 bytes more after \d+ are above the limit, maxBytes = 16777216 of GltfReader\.read"""))

    val shared = GltfBuilder()
    shared.accessor("VEC3", ComponentType.Byte, Array.fill(3 * 30_000)(1.0))
    val primitives = (1 to 1000).map(i => s"""{"attributes":{"POSITION":0,"_$i":0}}""").mkString(",")
    val thousand = refusal(shared.embedded(s""""scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],"meshes":[{"primitives":[$primitives]}]"""))
    assert(thousand.matches("""test\.gltf: node 0 / mesh 0 / primitive 1\d: \d+ bytes more after \d+ are above the limit, maxBytes = 16777216 of GltfReader\.read"""))

    val scales = (1 to 1000).map(i => s"""{"mesh":0,"scale":[1,2,$i]}""").mkString(",")
    val baked = refusal(shared.embedded(s""""scenes":[{"nodes":[${(0 until 1000).mkString(",")}]}],"nodes":[$scales],$mesh"""))
    assert(baked.matches("""test\.gltf: node 1\d: \d+ bytes more after \d+ are above the limit, maxBytes = 16777216 of GltfReader\.read"""))

    val copies = triangle()
    copies.declare(""""componentType":5120,"count":1000000,"type":"VEC3"""")
    assert(refusal(copies.embedded(s""""scenes":[{"nodes":[0]}],$mesh,"nodes":[{"mesh":0,"extensions":{"EXT_mesh_gpu_instancing":""" +
      """{"attributes":{"TRANSLATION":1}}}}]""")).contains("EXT_mesh_gpu_instancing: 72000000 bytes more after"))
  }
}
