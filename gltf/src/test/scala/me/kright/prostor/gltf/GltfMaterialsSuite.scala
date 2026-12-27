package me.kright.prostor.gltf

import me.kright.prostor.model.*

import java.lang.foreign.ValueLayout.JAVA_BYTE
import scala.collection.immutable.ArraySeq

class GltfMaterialsSuite extends GltfSuite {
  private val png = Array(0x89, 'P', 'N', 'G', 1, 2, 3, 4).map(_.toByte)
  private val dds = "DDS |".getBytes
  private val jpeg = Array(0xFF, 0xD8, 0xFF, 0xE0).map(_.toByte)

  /** one triangle with this material; textures 0 to 4 */
  private def ofMaterial(material: String, uvSets: Int = 2): (material: Material, mesh: Mesh, notes: ArraySeq[String]) = {
    write("textures/a b.jpg", jpeg)
    val builder = GltfBuilder()
    builder.accessor("VEC3", ComponentType.Float, Array(0, 0, 0, 1, 0, 0, 0, 1, 0))
    builder.accessor("VEC2", ComponentType.Float, Array(0, 0, 1, 0, 0, 1))
    builder.accessor("VEC2", ComponentType.Float, Array(5, 5, 6, 5, 5, 6))
    val image = builder.view(png)
    val blocks = builder.view(dds)
    val uvs = Vector.tabulate(uvSets)(set => s""","TEXCOORD_$set":${set + 1}""").mkString
    val model = read(builder.embedded(
      s""""scenes":[{"nodes":[0]}],"nodes":[{"mesh":0}],"materials":[$material],
         |"meshes":[{"primitives":[{"material":0,"attributes":{"POSITION":0$uvs}}]}],
         |"images":[{"bufferView":$image,"mimeType":"image/png"},{"uri":"textures/a%20b.jpg"},{"bufferView":$blocks}],
         |"samplers":[{"wrapS":33071,"wrapT":33648,"magFilter":9728},{"magFilter":9729}],
         |"textures":[{"source":0},{"source":1,"sampler":0},{"source":0,"sampler":1},{"source":1},{"extensions":{"EXT_texture_webp":{"source":0}}},
         | {"source":0,"extensions":{"MSFT_texture_dds":{"source":2}}}]
         |""".stripMargin))
    val part = model.root.children(0).parts(0)
    (material = part.material, mesh = part.mesh, notes = model.notes)
  }

  test("an empty material has the defaults of the specification, not those of Material") {
    assert(ofMaterial("{}").material == Material("material 0", metallic = 1, roughness = 1))
  }

  test("every factor comes to its place, emission is multiplied by its strength") {
    val made = ofMaterial(
      """{"name":"all","doubleSided":true,"alphaMode":"MASK","alphaCutoff":0.3,"emissiveFactor":[1,0.5,0.25],
        |"pbrMetallicRoughness":{"baseColorFactor":[0.1,0.2,0.3,0.4],"metallicFactor":0.5,"roughnessFactor":0.6},
        |"extensions":{"KHR_materials_emissive_strength":{"emissiveStrength":1000},"KHR_materials_transmission":{"transmissionFactor":0.7},
        |"KHR_materials_specular":{"specularFactor":0.3,"specularColorFactor":[1,1,1]}}}
        |""".stripMargin)
    assert(made.material == Material("all", state = MaterialState.CutOut(0.3), doubleSided = true, baseColor = LinearColor(0.1, 0.2, 0.3),
      opacity = 0.4, transmission = 0.7, metallic = 0.5, roughness = 0.6, specular = 0.3, emission = LinearColor(1000, 500, 250)))
    assert(made.notes.isEmpty)
    assert(ofMaterial("""{"alphaMode":"BLEND"}""").material.state == MaterialState.Blended)
    assert(ofMaterial("""{"alphaMode":"MASK"}""").material.state == MaterialState.CutOut(0.5))
    assert(ofMaterial("""{"alphaMode":"OPAQUE","alphaCutoff":0.1}""").material.state == MaterialState.Opaque)
  }

  test("a number out of its range is taken as the nearest that a material may have, with a note") {
    val made = ofMaterial(
      """{"name":"odd","emissiveFactor":[1,0,-1],"occlusionTexture":{"index":0,"strength":2},
        |"pbrMetallicRoughness":{"baseColorFactor":[-0.1,1.5,0.3,1.2],"metallicFactor":2,"roughnessFactor":-0.5},
        |"extensions":{"KHR_materials_emissive_strength":{"emissiveStrength":1e39},"KHR_materials_transmission":{"transmissionFactor":1.1},
        |"KHR_materials_specular":{"specularFactor":1.2},"KHR_materials_diffuse_transmission":{"diffuseTransmissionFactor":-1}}}
        |""".stripMargin)
    val material = made.material
    assert(material.baseColor == LinearColor(0, 1.5, 0.3) && material.emission == LinearColor(Float.MaxValue, 0, 0))
    assert((material.opacity, material.metallic, material.roughness, material.transmission) == (1.0, 1.0, 0.0, 1.0))
    assert((material.specular, material.diffuseTransmission, material.occlusionStrength) == (1.0, 0.0, 1.0))
    val taken = made.notes.filter(_.contains("taken as")).map(_.stripPrefix("material 0 'odd': "))
    assert(taken.toSet == Set("baseColorFactor is -0.1, taken as 0.0", "the alpha of baseColorFactor is 1.2, taken as 1.0", "metallicFactor is 2.0, taken as 1.0",
      "roughnessFactor is -0.5, taken as 0.0", s"the emission is 1.0E39, taken as ${Float.MaxValue.toDouble}", "the emission is -1.0E39, taken as 0.0",
      "transmissionFactor is 1.1, taken as 1.0", "specularFactor is 1.2, taken as 1.0", "diffuseTransmissionFactor is -1.0, taken as 0.0",
      "the strength of occlusionTexture is 2.0, taken as 1.0"))
  }

  test("the colour and the maps of a reflection are left out with a note each, its factor is taken") {
    val made = ofMaterial(
      """{"name":"cloth","extensions":{"KHR_materials_specular":{"specularFactor":0.5,"specularColorFactor":[1,0.5,1],"specularTexture":{"index":0},
        |"specularColorTexture":{"index":0}}}}""".stripMargin)
    assert(made.material.specular == 0.5)
    assert(made.notes == ArraySeq("specularTexture", "specularColorTexture", "specularColorFactor").map(what =>
      s"material 0 'cloth': the $what of KHR_materials_specular left out, its specularFactor alone is taken"))
    assert(ofMaterial("""{"extensions":{"KHR_materials_specular":{}}}""").material.specular == 1)
  }

  test("the light that a leaf lets through: its share, its colour as a part of the base colour; notes tell of maps and of a colour brighter than that") {
    def leaf(base: String, numbers: String) = ofMaterial(
      s"""{"name":"leaf","pbrMetallicRoughness":{$base},"extensions":{"KHR_materials_diffuse_transmission":{$numbers}}}""")
    val plain = leaf(""""baseColorFactor":[0.5,0.8,0.4,1]""", """"diffuseTransmissionFactor":0.5,"diffuseTransmissionColorFactor":[0.25,0.8,0.1]""")
    assert(plain.material.diffuseTransmission == 0.5 && plain.material.diffuseTransmissionColor == LinearColor(0.5, 1, 0.25) && plain.notes.isEmpty)
    val mapped = leaf(""""baseColorTexture":{"index":0}""",
      """"diffuseTransmissionFactor":0.4,"diffuseTransmissionColorTexture":{"index":0},"diffuseTransmissionColorFactor":[1,1,0.5]""")
    assert(mapped.material.diffuseTransmissionColor == LinearColor(1, 1, 0.5) && mapped.notes.isEmpty)

    val note = "material 0 'leaf': the light that KHR_materials_diffuse_transmission lets through"
    val otherMap = leaf(""""baseColorTexture":{"index":0}""", """"diffuseTransmissionFactor":0.4,"diffuseTransmissionColorTexture":{"index":1}""")
    assert(otherMap.material.diffuseTransmission == 0.4 && otherMap.notes == ArraySeq(s"$note has the map of the base colour, not that of its own"))
    val brighter = leaf(""""baseColorFactor":[0.5,0.5,0.5,1]""", """"diffuseTransmissionFactor":0.4""")
    assert(brighter.material.diffuseTransmissionColor == LinearColor.white && brighter.notes == ArraySeq(s"$note is no brighter than the base colour"))
    val masked = leaf(""""baseColorFactor":[1,1,1,1]""", """"diffuseTransmissionFactor":1,"diffuseTransmissionTexture":{"index":0}""")
    assert(masked.material.diffuseTransmission == 0 && masked.notes == ArraySeq(
      "material 0 'leaf': KHR_materials_diffuse_transmission ignored: it has a diffuseTransmissionTexture"))
    val blended = ofMaterial("""{"name":"leaf","alphaMode":"BLEND","extensions":{"KHR_materials_diffuse_transmission":{"diffuseTransmissionFactor":1}}}""")
    assert(blended.material.diffuseTransmission == 0 && blended.notes == ArraySeq("material 0 'leaf': KHR_materials_diffuse_transmission ignored: it is blended"))
  }

  test("maps come to their places with their wrapping, the bytes of the images as they are, one object for one texture") {
    val material = ofMaterial(
      """{"pbrMetallicRoughness":{"baseColorTexture":{"index":0},"metallicRoughnessTexture":{"index":1}},"normalTexture":{"index":2,"scale":0.8},
        |"occlusionTexture":{"index":1,"strength":0.9},"emissiveTexture":{"index":3}}""".stripMargin).material
    val color = material.baseColorMap.nn
    val surface = material.surfaceMap.nn
    assert((color.wrapU, color.wrapV, color.smooth) == (Wrap.Repeat, Wrap.Repeat, true))
    assert((surface.wrapU, surface.wrapV, surface.smooth) == (Wrap.Clamp, Wrap.Mirror, false))
    assert(material.normalMap.nn.smooth && material.normalScale == 0.8 && material.occlusionStrength == 0.9)
    assert((material.occlusionMap.nn.eq(surface)) && (material.normalMap.nn.image.eq(color.image)))
    assert(material.emissionMap.nn.image.eq(surface.image))

    (color.image, surface.image) match {
      case (first: EncodedImage, second: EncodedImage) =>
        assert(first.name == "image 0" && first.bytes.toArray(JAVA_BYTE).sameElements(png))
        assert(second.name == "textures/a%20b.jpg" && second.bytes.toArray(JAVA_BYTE).sameElements(jpeg))
      case other => fail(s"$other are not encoded")
    }
  }

  test("a texture that is there in DDS too is taken from it") {
    ofMaterial("""{"normalTexture":{"index":5}}""").material.normalMap.nn.image match {
      case image: EncodedImage => assert(image.bytes.toArray(JAVA_BYTE).sameElements(dds))
      case other => fail(s"$other is not encoded")
    }
  }

  test("a texture without a source that is read is left out with a note") {
    val made = ofMaterial("""{"normalTexture":{"index":4}}""")
    assert(made.material.normalMap == null)
    assert(made.notes == ArraySeq("material 0 / normalTexture / texture 4: left out, it has no source that is read here"))
  }

  test("a transform of uv is that of the first map, another one is a note; its rotation takes v to u") {
    def transform(numbers: String) = s""""extensions":{"KHR_texture_transform":{$numbers}}"""
    val first = transform(""""offset":[0.1,0.2],"rotation":0.3,"scale":[2,3]""")
    val same = ofMaterial(s"""{"pbrMetallicRoughness":{"baseColorTexture":{"index":0,$first}},"normalTexture":{"index":0,$first}}""")
    assert(same.material.uv == UvTransform(Uv(0.1, 0.2), -0.3, Uv(2, 3)) && same.notes.isEmpty)
    val turned = ofMaterial(s"""{"normalTexture":{"index":0,${transform(s""""rotation":${Math.PI / 2}""")}}}""").material.uv(Uv(0, 1))
    assert(Math.abs(turned.u - 1) < 1e-12 && Math.abs(turned.v) < 1e-12)

    val other = ofMaterial(s"""{"name":"x","pbrMetallicRoughness":{"baseColorTexture":{"index":0}},"normalTexture":{"index":0,$first}}""")
    assert(other.material.uv == UvTransform.identity && other.material.normalMap != null)
    assert(other.notes == ArraySeq("material 0 'x' / normalTexture: its KHR_texture_transform ignored, that of the maps before it is taken"))
  }

  test("all maps read one set of uv, that of the first map; a map of another set is left out with a note") {
    val second = ofMaterial("""{"pbrMetallicRoughness":{"baseColorTexture":{"index":0,"texCoord":1}},"occlusionTexture":{"index":0,"texCoord":1}}""")
    assert(second.mesh.surface.u(0) == 5.0 && second.material.occlusionMap != null && second.notes.isEmpty)

    val mixed = ofMaterial("""{"pbrMetallicRoughness":{"baseColorTexture":{"index":0}},"occlusionTexture":{"index":0,"texCoord":1}}""")
    assert(mixed.mesh.surface.u(0) == 0.0 && mixed.material.occlusionMap == null)
    assert(mixed.notes == ArraySeq("material 0 / occlusionTexture: left out, it reads TEXCOORD_1 and the maps before it TEXCOORD_0"))

    val overridden = ofMaterial("""{"normalTexture":{"index":0,"extensions":{"KHR_texture_transform":{"texCoord":1}}}}""")
    assert(overridden.mesh.surface.u(0) == 5.0)
  }

  test("a material with maps on a mesh without uv is a note") {
    assert(ofMaterial("""{"normalTexture":{"index":0,"texCoord":1}}""", uvSets = 1).notes ==
      ArraySeq("mesh 0 / primitive 0: its material has maps, but there is no TEXCOORD_1: uv are 0"))
  }

  test("a transmission with a texture and unknown extensions are ignored with notes") {
    val made = ofMaterial(
      """{"name":"paint","extensions":{"KHR_materials_clearcoat":{"clearcoatFactor":1},
        |"KHR_materials_transmission":{"transmissionFactor":1,"transmissionTexture":{"index":0}}}}""".stripMargin)
    assert(made.material.transmission == 0.0)
    assert(made.notes == ArraySeq(
      "material 0 'paint': KHR_materials_transmission ignored: it has a transmissionTexture",
      "material 0 'paint': KHR_materials_clearcoat ignored"))
  }

  test("prostor_material of extras is a slot, the numbers beside it are its numbers, the rest is a note") {
    val made = ofMaterial("""{"extras":{"prostor_material":"asphalt","wetness":0.3,"lanes":2,"tint":[1,0,0],"old":true}}""")
    val slot = made.material.slot.nn
    assert(slot.name == "asphalt" && slot.numbers == Map("wetness" -> 0.3, "lanes" -> 2.0) && slot.maps.isEmpty)
    assert(made.notes == ArraySeq(
      "material 0: 'tint' of its extras left out, it is not a number", "material 0: 'old' of its extras left out, it is not a number"))
  }

  test("extras may be any JSON") {
    for (extras <- Vector("5", "null", "\"text\"", "[1,{\"a\":[]}]", "true", "{}", """{"other":{"deep":[[1]]}}""")) {
      val made = ofMaterial(s"""{"extras":$extras}""")
      assert(made.material.slot == null && made.notes.isEmpty, extras)
    }
  }
}
