package me.kright.prostor.examples.street

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.glsl.GlslPiece
import me.kright.prostor.model.*
import me.kright.prostor.scene.{MaterialType, VertexMovement}
import me.kright.prostor.vulkan.struct.{GpuStruct, Pad}

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

final case class FirstStartLook(size: Float, wet: Float, pad: Pad[8] = Pad()) derives GpuStruct

/** Seven types of materials as a game has them, with some fifty lines of a surface each, three of them traced. */
object FirstStartTypes {
  private val noise: GlslPiece = new GlslPiece("first_start_noise", ArraySeq.empty,
    """float hashOf(vec2 p) { return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453); }
      |float noiseOf(vec2 p) {
      |  vec2 i = floor(p), f = fract(p), u = f * f * (3.0 - 2.0 * f);
      |  return mix(mix(hashOf(i), hashOf(i + vec2(1.0, 0.0)), u.x), mix(hashOf(i + vec2(0.0, 1.0)), hashOf(i + vec2(1.0, 1.0)), u.x), u.y);
      |}
      |float cloudOf(vec2 p, int octaves) {
      |  float sum = 0.0, share = 0.5;
      |  for (int i = 0; i < octaves; i++) { sum += share * noiseOf(p); p = mat2(1.6, 1.2, -1.2, 1.6) * p; share *= 0.5; }
      |  return sum;
      |}
      |""".stripMargin)

  private def surface(name: String, body: String): String =
    s"""Surface surface(SurfacePoint at, MaterialRow row, FirstStartLook own) {
       |  Surface s = standardSurface(at, row);
       |  vec2 p = (vec2(at.origin.xz) + at.place.xz) / own.size;
       |  float pixel = max(length(dFdx(at.place)), length(dFdy(at.place)));
       |  float wide = cloudOf(p, 5), middle = cloudOf(7.0 * p + 3.0, 4), fine = cloudOf(41.0 * p, 3) * (1.0 - smoothstep(0.1, 0.5, pixel));
       |$body
       |  vec2 lean = vec2(cloudOf(41.0 * p + vec2(0.1, 0.0), 3), cloudOf(41.0 * p + vec2(0.0, 0.1), 3)) - fine;
       |  s.normal = normalize(s.normal + 0.3 * vec3(lean.x, 0.0, lean.y));
       |  return s;
       |}
       |""".stripMargin

  private def typeOf(name: String, isTraced: Boolean = false, movement: VertexMovement | Null = null)(body: String): MaterialType[FirstStartLook] =
    MaterialType(name, surface(name, body), movement, ArraySeq(noise), isTraced)((slot, _) => FirstStartLook(slot.numbers("size").toFloat, slot.numbers("wet").toFloat))

  val road: MaterialType[FirstStartLook] = typeOf("road", isTraced = true)(
    """  float tyre = exp(-pow(4.0 * (abs(p.x) - 0.6), 2.0));
      |  float puddle = smoothstep(0.45, 0.6, wide) * own.wet * (1.0 - 0.7 * tyre);
      |  s.color *= mix(0.6, 1.2, middle) * mix(1.0, 0.7, tyre) * mix(1.0, 0.4, puddle);
      |  s.roughness = mix(mix(0.9, 0.7, tyre), 0.04, puddle);
      |  for (int i = 0; i < 4; i++) { float crack = abs(noiseOf(3.0 * p + float(i) * 17.0) - 0.5); s.color *= mix(0.5, 1.0, smoothstep(0.0, 0.03, crack)); }""".stripMargin)
  val paint: MaterialType[FirstStartLook] = typeOf("paint", isTraced = true)(
    """  float flake = hashOf(floor(900.0 * p));
      |  float dirt = smoothstep(0.4, 0.8, wide * middle * 3.0);
      |  s.color = mix(s.color * mix(0.8, 1.3, flake), vec3(0.2, 0.17, 0.13), dirt);
      |  s.roughness = mix(0.08, 0.85, dirt);""".stripMargin)
  val pane: MaterialType[FirstStartLook] = typeOf("pane", isTraced = true)(
    """  float drop = smoothstep(0.7, 0.75, noiseOf(60.0 * p)) * own.wet;
      |  float smear = smoothstep(0.5, 0.7, wide);
      |  s.alpha = mix(s.alpha, 0.6, 0.3 * smear + 0.2 * drop);
      |  s.roughness = mix(0.03, 0.3, smear);""".stripMargin)
  val meadow: MaterialType[FirstStartLook] = typeOf("meadow")(
    """  vec3 dry = vec3(0.35, 0.3, 0.12), wetGrass = vec3(0.08, 0.16, 0.03), soil = vec3(0.12, 0.08, 0.05);
      |  s.color = mix(mix(dry, wetGrass, smoothstep(0.3, 0.7, wide)), soil, smoothstep(0.6, 0.8, middle)) * mix(0.6, 1.4, fine);
      |  s.roughness = 0.95;""".stripMargin)
  val leaves: MaterialType[FirstStartLook] = typeOf("leaves", movement = VertexMovement("vec3 moved(VertexPoint at, FirstStartLook own) { return at.place + 0.05 * sin(at.place.yzx * 3.0); }", reach = 0.1))(
    """  s.alpha = smoothstep(0.3, 0.35, noiseOf(20.0 * p + at.place.y * 9.0));
      |  s.color *= mix(vec3(0.7, 1.0, 0.5), vec3(1.2, 1.0, 0.4), wide);""".stripMargin)
  val wall: MaterialType[FirstStartLook] = typeOf("wall")(
    """  vec2 brick = vec2(4.0 * (at.place.x + at.place.z), 12.0 * at.place.y);
      |  brick.x += 0.5 * mod(floor(brick.y), 2.0);
      |  vec2 edge = abs(fract(brick) - 0.5);
      |  float mortar = smoothstep(0.42, 0.48, max(edge.x, edge.y));
      |  s.color = mix(s.color * mix(0.7, 1.3, hashOf(floor(brick))), vec3(0.6), mortar) * mix(0.7, 1.1, middle);
      |  s.roughness = 0.9;""".stripMargin)
  val signs: MaterialType[FirstStartLook] = typeOf("signs")(
    """  float worn = smoothstep(0.35, 0.6, middle) * smoothstep(0.2, 0.6, wide);
      |  s.alpha *= 1.0 - 0.8 * worn;
      |  s.color *= mix(0.8, 1.0, fine);
      |  s.roughness = 0.6;""".stripMargin)

  val all: ArraySeq[MaterialType[FirstStartLook]] = ArraySeq(road, paint, pane, meadow, leaves, wall, signs)

  def materialOf(own: MaterialType[?]): Material = {
    val slot = MaterialSlot(own.name, numbers = Map("size" -> 5, "wet" -> 0.6), maps = Map.empty)
    val plain = Material(own.name, baseColor = LinearColor(0.4, 0.4, 0.4), roughness = 0.5, slot = slot)
    own.name match {
      case "pane" => plain.copy(state = MaterialState.Blended, baseColor = LinearColor(0.1, 0.1, 0.1), opacity = 0.3, doubleSided = true)
      case "leaves" => plain.copy(state = MaterialState.CutOut(0.5), doubleSided = true, diffuseTransmission = 0.3)
      case "signs" => plain.copy(state = MaterialState.Marking())
      case _ => plain
    }
  }

  /** what stands of each type */
  def model(own: MaterialType[?])(using Arena): Model = {
    val mesh = own.name match {
      case "paint" | "leaves" => SolidMesh.sphere(own.name, 0.8, rings = 48)
      case "pane" => SolidMesh.pane(own.name, Pga3dPoint(-1, 0, 0), Pga3dPoint(1, 0, 0), Pga3dPoint(1, 2, 0), Pga3dPoint(-1, 2, 0))
      case "wall" => SolidMesh.box(own.name, -1, 0, -0.1, 1, 2, 0.1)
      case _ => SolidMesh.pane(own.name, Pga3dPoint(-1, 0.15, 1), Pga3dPoint(1, 0.15, 1), Pga3dPoint(1, 0.15, -1), Pga3dPoint(-1, 0.15, -1))
    }
    Model(mesh, materialOf(own))
  }
}
