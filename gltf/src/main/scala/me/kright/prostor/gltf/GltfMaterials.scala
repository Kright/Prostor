package me.kright.prostor.gltf

import me.kright.prostor.gltf.json.*
import me.kright.prostor.model.*

import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Materials of the file, each made once. */
final class GltfMaterials(file: GltfFile, textures: GltfTextures, notes: mutable.Growable[String], root: GltfPlace) {
  private val known = mutable.HashMap.empty[Int, GltfMaterial]
  private lazy val default = material(MaterialJson(name = Some("default")), "default", root / "the default material")

  def apply(index: Option[Int], user: GltfPlace): GltfMaterial =
    index match {
      case None => default
      case Some(i) =>
        known.getOrElseUpdate(i, {
          val json = user.element(file.materials, i, "material")
          material(json, json.name.getOrElse(s"material $i"), root / GltfPlace.label("material", i, json.name))
        })
    }

  private def material(json: MaterialJson, name: String, place: GltfPlace): GltfMaterial = {
    val pbr = json.pbrMetallicRoughness.getOrElse(PbrJson())
    val maps = GltfMaps(textures, notes, place)
    // the first map decides which uv all of them read and how they are moved
    val baseColorMap = maps.read("baseColorTexture", pbr.baseColorTexture)
    val normalMap = maps.read("normalTexture", json.normalTexture)
    val surfaceMap = maps.read("metallicRoughnessTexture", pbr.metallicRoughnessTexture)
    val occlusionMap = maps.read("occlusionTexture", json.occlusionTexture)
    val emissionMap = maps.read("emissiveTexture", json.emissiveTexture)

    val baseColor = place.numbers(pbr.baseColorFactor.getOrElse(ArraySeq(1.0, 1.0, 1.0, 1.0)), 4, "baseColorFactor")
    val color = light(baseColor, "baseColorFactor", place)
    val through = lightThrough(json, color, place)
    val result = Material(name,
      state = state(json, place),
      doubleSided = json.doubleSided,
      baseColor = color,
      opacity = share(baseColor(3), "the alpha of baseColorFactor", place),
      transmission = transmission(json, place),
      metallic = share(pbr.metallicFactor, "metallicFactor", place),
      roughness = share(pbr.roughnessFactor, "roughnessFactor", place),
      specular = specular(json, place),
      diffuseTransmission = through.share,
      diffuseTransmissionColor = through.color,
      emission = emission(json, place),
      baseColorMap = baseColorMap,
      normalMap = normalMap,
      normalScale = place.finite(json.normalTexture.fold(1.0)(_.scale), "the scale of normalTexture"),
      surfaceMap = surfaceMap,
      occlusionMap = occlusionMap,
      occlusionStrength = share(json.occlusionTexture.fold(1.0)(_.strength), "the strength of occlusionTexture", place),
      emissionMap = emissionMap,
      uv = maps.transform,
      slot = slot(json, place))

    for (name <- json.extensions.names if !GltfExtensions.ofMaterials.contains(name)) {
      notes += place.note(s"$name ignored")
    }
    GltfMaterial(result, maps.uvSet)
  }

  private def share(value: Double, what: String, place: GltfPlace): Double = within(place.finite(value, what), most = 1, what, place)

  /** what is brighter than 1 stays so, it is no harm */
  private def light(values: ArraySeq[Double], what: String, place: GltfPlace): LinearColor = {
    def channel(i: Int): Double = within(values(i), most = Float.MaxValue, what, place)
    LinearColor(channel(0), channel(1), channel(2))
  }

  /** into what a [[Material]] takes, for other programs write such files and show them */
  private def within(value: Double, most: Double, what: String, place: GltfPlace): Double = {
    val taken = Math.clamp(value, 0.0, most)
    if (taken != value) notes += place.note(s"$what is $value, taken as $taken")
    taken
  }

  private def state(json: MaterialJson, place: GltfPlace): MaterialState =
    json.alphaMode match {
      case "OPAQUE" => MaterialState.Opaque
      case "MASK" => MaterialState.CutOut(place.finite(json.alphaCutoff, "alphaCutoff"))
      case "BLEND" => MaterialState.Blended
      case other => place.refuse(s"alphaMode is '$other', not OPAQUE, MASK or BLEND")
    }

  private def emission(json: MaterialJson, place: GltfPlace): LinearColor = {
    val factor = place.numbers(json.emissiveFactor.getOrElse(ArraySeq(0.0, 0.0, 0.0)), 3, "emissiveFactor")
    val strength = GltfJson.extension[EmissiveStrengthJson](json.extensions, GltfExtensions.emissiveStrength, place)
      .fold(1.0)(extension => place.finite(extension.emissiveStrength, "emissiveStrength"))
    light(factor.map(value => place.finite(value * strength, "the emission")), "the emission", place)
  }

  private def transmission(json: MaterialJson, place: GltfPlace): Double =
    GltfJson.extension[TransmissionJson](json.extensions, GltfExtensions.transmission, place) match {
      case None => 0.0
      case Some(extension) if extension.transmissionTexture.isDefined =>
        notes += place.note(s"${GltfExtensions.transmission} ignored: it has a transmissionTexture")
        0.0
      case Some(extension) => share(extension.transmissionFactor, "transmissionFactor", place)
    }

  private def specular(json: MaterialJson, place: GltfPlace): Double =
    GltfJson.extension[SpecularJson](json.extensions, GltfExtensions.specular, place) match {
      case None => 1.0
      case Some(extension) =>
        def leftOut(what: String): Unit = notes += place.note(s"the $what of ${GltfExtensions.specular} left out, its specularFactor alone is taken")
        if (extension.specularTexture.isDefined) leftOut("specularTexture")
        if (extension.specularColorTexture.isDefined) leftOut("specularColorTexture")
        if (extension.specularColorFactor.exists(place.numbers(_, 3, "specularColorFactor").exists(_ != 1))) leftOut("specularColorFactor")
        share(extension.specularFactor, "specularFactor", place)
    }

  /** The colour of the file is by itself, that of a [[Material]] is a share of the base colour with its map. */
  private def lightThrough(json: MaterialJson, base: LinearColor, place: GltfPlace): (share: Double, color: LinearColor) =
    GltfJson.extension[DiffuseTransmissionJson](json.extensions, GltfExtensions.diffuseTransmission, place) match {
      case None => (share = 0.0, color = LinearColor.white)
      case Some(_) if json.alphaMode == "BLEND" =>
        notes += place.note(s"${GltfExtensions.diffuseTransmission} ignored: it is blended")
        (share = 0.0, color = LinearColor.white)
      case Some(extension) if extension.diffuseTransmissionTexture.isDefined =>
        notes += place.note(s"${GltfExtensions.diffuseTransmission} ignored: it has a diffuseTransmissionTexture")
        (share = 0.0, color = LinearColor.white)
      case Some(extension) =>
        val factor = light(place.numbers(extension.diffuseTransmissionColorFactor.getOrElse(ArraySeq(1.0, 1.0, 1.0)), 3, "diffuseTransmissionColorFactor"),
          "diffuseTransmissionColorFactor", place)
        val baseMap = json.pbrMetallicRoughness.flatMap(_.baseColorTexture).map(_.index)
        if (extension.diffuseTransmissionColorTexture.map(_.index) != baseMap) {
          notes += place.note(s"the light that ${GltfExtensions.diffuseTransmission} lets through has the map of the base colour, not that of its own")
        }
        def ofBase(through: Double, base: Double): Double = if (through >= base) 1 else through / base
        val color = LinearColor(ofBase(factor.r, base.r), ofBase(factor.g, base.g), ofBase(factor.b, base.b))
        if (factor.r > base.r || factor.g > base.g || factor.b > base.b) {
          notes += place.note(s"the light that ${GltfExtensions.diffuseTransmission} lets through is no brighter than the base colour")
        }
        (share = share(extension.diffuseTransmissionFactor, "diffuseTransmissionFactor", place), color = color)
    }

  /** `prostor_material` is its name, the numbers beside it are its numbers */
  private def slot(json: MaterialJson, place: GltfPlace): MaterialSlot | Null =
    json.extras.get(GltfMaterials.slotKey) match {
      case None => null
      case Some(nameJson) =>
        val name = GltfJson.string(nameJson)
          .getOrElse(place.refuse(s"${GltfMaterials.slotKey} of its extras is not a string"))
        val numbers = json.extras.fields.flatMap(field => GltfJson.number(field.json).map(field.name -> place.finite(_, field.name))).toMap
        for (other <- json.extras.names if other != GltfMaterials.slotKey && !numbers.contains(other)) {
          notes += place.note(s"'$other' of its extras left out, it is not a number")
        }
        MaterialSlot(name, numbers, maps = Map.empty)
    }
}

object GltfMaterials {
  private inline val slotKey = "prostor_material"
}
