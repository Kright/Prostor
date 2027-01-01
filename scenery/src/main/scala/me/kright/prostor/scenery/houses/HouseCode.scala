package me.kright.prostor.scenery.houses

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.model.{ColorStream, LinearColor, SurfaceStream}
import me.kright.prostor.scenery.{HouseStyle, RoofStuff}

/** What the shader is told of a face, the same at all its corners: 56 bits, where the colour and the tangent of a vertex lie, for nothing of a house has a normal map.
 *
 * The colour goes as its square root, or the dark ones would have few steps; the rest as two numbers of 12 bits, which are a place in the square that a direction is packed into.
 *
 * @param surface the number of a [[HouseStyle]], or after all of them that of a [[RoofStuff]]
 * @param chance  of the house, 0 to 255: by it its rooms are lit, its door is painted
 * @param bay     metres
 * @param storey  metres from floor to floor
 * @param floors  up to 127; of a gable half its width at the eaves in quarters of a bay
 * @param isSight lit from below by night; one bit more, the sign of the tangent */
final case class HouseCode(color: LinearColor, chance: Int, surface: Int, foot: FloorKind = FloorKind.Upper, bay: Double = 3, storey: Double = 3, floors: Int = 0, isSight: Boolean = false) derives CanEqual {
  private val first = surface | HouseCode.step(bay, HouseCode.leastBay, HouseCode.bayStep) << 5 | foot.ordinal << 10
  private val second = HouseCode.step(storey, HouseCode.leastStorey, HouseCode.storeyStep) | Math.clamp(floors, 0, 127) << 5
  private val root = LinearColor(Math.sqrt(color.r), Math.sqrt(color.g), Math.sqrt(color.b))
  private val direction: Pga3dVector = {
    val (u, v) = ((first + 0.5) / 2048 - 1, (second + 0.5) / 2048 - 1)
    val z = 1 - Math.abs(u) - Math.abs(v)
    val behind = Math.max(-z, 0)
    Pga3dVector(u - Math.copySign(behind, u), v - Math.copySign(behind, v), z)
  }

  def isWall: Boolean = surface < HouseCode.roofs

  def write(vertex: Int, surfaces: SurfaceStream, colors: ColorStream): Unit = write(vertex, direction, surfaces, colors)

  /** for a house that may be turned: [[HouseCodeFrame.Wall]] or [[HouseCodeFrame.Roof]]
   *
   * @param normal of the face */
  def writeTurnable(vertex: Int, normal: Pga3dVector, surfaces: SurfaceStream, colors: ColorStream): Unit = {
    val lying = if (isWall) {
      val axes = new FaceAxes(normal)
      axes.right * direction.x + axes.upwards * direction.y + normal * direction.z
    } else {
      val y = (surface - HouseCode.roofs + 0.5) / 16 - 1
      Pga3dVector(Math.sqrt(1 - y * y), y, 0)
    }
    write(vertex, lying, surfaces, colors)
  }

  private def write(vertex: Int, lying: Pga3dVector, surfaces: SurfaceStream, colors: ColorStream): Unit = {
    surfaces.setTangent(vertex, lying, bitangentSign = if (isSight) -1 else 1)
    colors.set(vertex, root, chance / 255.0)
  }
}


object HouseCode {
  val leastBay = 1.0
  val bayStep = 0.2
  val leastStorey = 2.4
  val storeyStep = 0.1
  val mostStorey: Double = leastStorey + 31 * storeyStep
  /** where the numbers of [[RoofStuff]] begin */
  val roofs: Int = HouseStyle.values.length

  /** of what is no wall */
  def of(stuff: RoofStuff, color: LinearColor, chance: Int): HouseCode = HouseCode(color, chance, roofs + stuff.ordinal)

  /** the storey that can be told, no higher than the one asked for */
  def storeyWithin(metres: Double): Double = leastStorey + storeyStep * Math.clamp(Math.floor((metres - leastStorey) / storeyStep + 1e-6), 0.0, 31.0)

  val glsl: String =
    s"""struct HouseCode { vec3 color; float chance; int surface; int foot; float bay; float storey; int floors; bool isSight; };
       |
       |HouseCode houseCode(SurfacePoint at, int frame) {
       |  vec3 way = at.front ? at.tangent.xyz : -at.tangent.xyz;
       |  if (frame == ${HouseCodeFrame.Wall.ordinal}) {
       |    vec3 normal = at.front ? at.normal : -at.normal;
       |    vec3 right = normalize(cross(vec3(0.0, 1.0, 0.0), normal));
       |    way = vec3(dot(way, right), dot(way, cross(normal, right)), dot(way, normal));
       |  }
       |  vec2 square = way.xy / (abs(way.x) + abs(way.y) + abs(way.z));
       |  if (way.z < 0.0) square = (1.0 - abs(square.yx)) * mix(vec2(-1.0), vec2(1.0), greaterThanEqual(square, vec2(0.0)));
       |  ivec2 bits = ivec2(floor((square + 1.0) * 2048.0));
       |  HouseCode code;
       |  code.color = at.color.rgb * at.color.rgb;
       |  code.chance = floor(at.color.a * 255.0 + 0.5) / 255.0;
       |  code.surface = bits.x & 31;
       |  code.bay = ${leastBay.toFloat} + ${bayStep.toFloat} * float(bits.x >> 5 & 31);
       |  code.foot = bits.x >> 10;
       |  code.storey = ${leastStorey.toFloat} + ${storeyStep.toFloat} * float(bits.y & 31);
       |  code.floors = bits.y >> 5;
       |  if (frame == ${HouseCodeFrame.Roof.ordinal}) {
       |    code.surface = $roofs + int(floor((way.y + 1.0) * 16.0));
       |    code.floors = 0;
       |  }
       |  code.isSight = (at.front ? at.tangent.w : -at.tangent.w) < 0.0;
       |  return code;
       |}""".stripMargin

  private def step(value: Double, least: Double, step: Double): Int = Math.clamp(Math.round((value - least) / step), 0, 31)
}
