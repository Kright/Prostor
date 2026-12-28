package me.kright.prostor.scene

import me.kright.prostor.model.{MapRole, MaterialSlot, SlotMap, Texture}
import me.kright.prostor.vulkan.struct.{GpuStruct, GpuTexture, Pad}

final case class Tint(red: Float, green: Float, blue: Float, map: GpuTexture) derives GpuStruct

final case class Tiled(metres: Float, pad: Pad[12] = Pad()) derives GpuStruct

final case class Swing(metres: Float, pad: Pad[12] = Pad()) derives GpuStruct

final case class Wave(metres: Float, pad: Pad[12] = Pad()) derives GpuStruct

/** types of materials a program could have */
object TestTypes {
  def tintedSlot(red: Double, green: Double, blue: Double, map: Texture): MaterialSlot = {
    MaterialSlot("tinted", Map("red" -> red, "green" -> green, "blue" -> blue), Map("map" -> SlotMap(map, MapRole.Data)))
  }

  def tiledSlot(metres: Double): MaterialSlot = MaterialSlot("tiled", Map("metres" -> metres), Map.empty)

  def swingingSlot(metres: Double): MaterialSlot = MaterialSlot("swinging", Map("metres" -> metres), Map.empty)

  /** emits its colour, by the red of its map */
  val tinted: MaterialType[Tint] = MaterialType("tinted",
    """Surface surface(SurfacePoint at, MaterialRow row, Tint own) {
      |  Surface s = standardSurface(at, row);
      |  s.emission = 1000.0 * vec3(own.red, own.green, own.blue) * sampled(own.map, at.uv).r;
      |  return s;
      |}""".stripMargin) { (slot, maps) =>
    Tint(slot.numbers("red").toFloat, slot.numbers("green").toFloat, slot.numbers("blue").toFloat, maps("map"))
  }

  val stainedSlot: MaterialSlot = MaterialSlot("stained", Map.empty, Map.empty)

  /** of a colour that only its text knows */
  val stained: MaterialType[Wave] = MaterialType("stained",
    """Surface surface(SurfacePoint at, MaterialRow row, Wave own) {
      |  Surface s = standardSurface(at, row);
      |  s.color = vec3(0.25, 0.5, 1.0);
      |  return s;
      |}""".stripMargin)((_, _) => Wave(0))

  /** emits the colours of its vertices, whose depth a wave changes */
  val waving: MaterialType[Wave] = MaterialType("waving",
    """Surface surface(SurfacePoint at, MaterialRow row, Wave own) {
      |  Surface s = standardSurface(at, row);
      |  s.emission = 1000.0 * at.color.rgb;
      |  return s;
      |}""".stripMargin,
    VertexMovement("vec3 moved(VertexPoint at, Wave own) { return at.place + vec3(0.0, 0.0, own.metres * sin(7.0 * at.place.x)); }", reach = 0.3)) {
    (slot, _) => Wave(slot.numbers("metres").toFloat)
  }

  /** the same, and stands still */
  val colored: MaterialType[Wave] = MaterialType("colored",
    """Surface surface(SurfacePoint at, MaterialRow row, Wave own) {
      |  Surface s = standardSurface(at, row);
      |  s.emission = 1000.0 * at.color.rgb;
      |  return s;
      |}""".stripMargin)((_, _) => Wave(0))

  /** emits where in a tile of the world it is */
  val tiled: MaterialType[Tiled] = MaterialType("tiled",
    """Surface surface(SurfacePoint at, MaterialRow row, Tiled own) {
      |  Surface s = standardSurface(at, row);
      |  s.emission = 1000.0 * vec3(fract(worldUv(at, own.metres)), 0.0);
      |  return s;
      |}""".stripMargin)((slot, _) => Tiled(slot.numbers("metres").toFloat))

  /** moves its vertices up, the more the farther along x */
  val swinging: MaterialType[Swing] = MaterialType("swinging",
    "Surface surface(SurfacePoint at, MaterialRow row, Swing own) { return standardSurface(at, row); }",
    VertexMovement("vec3 moved(VertexPoint at, Swing own) { return at.place + vec3(0.0, own.metres * sin(3.0 * at.place.x), 0.0); }", reach = 0.5)) {
    (slot, _) => Swing(slot.numbers("metres").toFloat)
  }
}
