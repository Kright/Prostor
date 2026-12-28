package me.kright.prostor.examples.town

import me.kright.prostor.model.*

import java.lang.foreign.Arena

/** Of all that is made here, in one arena: equal ones are there once. */
final class TownMaterials(using Arena) {
  private val noise = TownPictures.noise
  val facade: Material = FacadeMaterial.material(noise)
  val window: Material = WindowMaterial.material
  val roof: Material = TownPictures.tiles.material("roof", TownPictures.tileMetres, roughness = 0.85)
  val sign: Material = Material("sign", roughness = 0.5, baseColorMap = ShopSigns.texture)
  val cloth: Material = Material("cloth", roughness = 0.9, doubleSided = true, diffuseTransmission = 0.35)
  val clock: Material = Material("clock", MaterialState.CutOut(0.5), roughness = 0.5, baseColorMap = ClockFace.texture, emissionMap = ClockFace.texture, emission = LinearColor.black)
  val water: Material = Material("water", doubleSided = true, baseColor = LinearColor(0.03, 0.05, 0.05), roughness = 0.08)

  val setts: Material = PavingMaterial(TownPictures.setts.material("setts", TownPictures.settMetres, roughness = 0.8), noise)
  val slabs: Material = PavingMaterial(TownPictures.slabs.material("slabs", TownPictures.slabMetres, roughness = 0.85), noise)
  val asphalt: Material = PavingMaterial(TownPictures.asphalt.material("asphalt", TownPictures.asphaltMetres, roughness = 0.85), noise)
  val grass: Material = PavingMaterial(Material("grass", roughness = 0.95, diffuseRoughness = 0.9, baseColorMap = TownPictures.grass, uv = UvTransform(scale = Uv(0.14, 0.14))), noise)
  val land: Material = Material("land", roughness = 0.95, diffuseRoughness = 0.9)
  /** a line of light stones in the road */
  val line: Material = Material("line", MaterialState.Marking(), baseColor = LinearColor(0.42, 0.40, 0.36), roughness = 0.8, diffuseRoughness = 0.8)
  val rail: Material = Material("rail", MaterialState.Marking(1), baseColor = LinearColor(0.45, 0.44, 0.42), metallic = 0.9, roughness = 0.32)
  val groove: Material = Material("groove", MaterialState.Marking(1), baseColor = LinearColor(0.012, 0.012, 0.012), roughness = 0.9)
}
