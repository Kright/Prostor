package me.kright.prostor.scene

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}
import me.kright.prostor.view.{DirectionalLight, Illuminance, PlainEnvironment, Radiance}
import me.kright.prostor.importer.{ImportSettings, MeshShapes, ModelImport}
import me.kright.prostor.model.*
import me.kright.prostor.vulkan.struct.{GpuStruct, Pad}

import java.lang.foreign.Arena
import java.util.concurrent.ForkJoinPool
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** @param shift to the eye, a share of the way */
final case class GroundPaint(shift: Float, pad: Pad[12] = Pad()) derives GpuStruct

/** A square of hilly asphalt with lines on it every 12 metres and squares, laid upon it as meshes that share no vertex with it, all with versions of the
 * import. Everything only glows: red are markings, blue things that stand about, green is the distance in metres. */
final class MarkedGround(metresAbove: Double)(using Arena) {
  import MarkedGround.*

  val ground: Model = prepared(ArraySeq.tabulate(tiles * tiles) { i =>
    MeshPart(MeshShapes.terrain(cells = 24, west + side * (i % tiles), south + side * (i / tiles), side, height), materialOf("ground"))
  })

  val things: ArraySeq[Placement] = {
    val random = new Random(4)
    ArraySeq.fill(300) {
      val z = 6 + 500 * Math.pow(random.nextDouble(), 2)
      val x = random.between(-0.6, 0.6) * z
      TestScenes.at(x, height(x, z), z)
    }
  }

  def markings(state: MaterialState, shift: Double): Model = prepared(
    ArraySeq.tabulate(tiles * tiles)(i => MeshPart(markingsOf(west + side * (i % tiles), south + side * (i / tiles)), materialOf("marking", state, shift = shift))))

  private def markingsOf(x: Double, z: Double): Mesh = {
    val rectangles = ArraySeq.newBuilder[(Double, Double, Double, Double)]
    for (i <- 0 until (side / step).toInt) {
      val at = step * (i + 0.5)
      rectangles += ((x + at - halfLine, z, 2 * halfLine, side))
      rectangles += ((x, z + at - halfLine, side, 2 * halfLine))
    }
    for (i <- 0 until 2; k <- 0 until 2) rectangles += ((x + 24 * i, z + 24 * k, halfSquare, halfSquare))
    val points = ArraySeq.newBuilder[Pga3dPoint]
    val triangles = ArraySeq.newBuilder[Int]
    var first = 0
    for ((left, near, width, length) <- rectangles.result()) {
      val columns = Math.ceil(width / 1.7).toInt
      val rows = Math.ceil(length / 1.7).toInt
      for (row <- 0 to rows; column <- 0 to columns) {
        val (px, pz) = (left + width * column / columns, near + length * row / rows)
        points += Pga3dPoint(px, height(px, pz) + metresAbove, pz)
      }
      for (row <- 0 until rows; column <- 0 until columns) {
        val corner = first + row * (columns + 1) + column
        triangles ++= Array(corner, corner + columns + 1, corner + columns + 2, corner, corner + columns + 2, corner + 1)
      }
      first += (rows + 1) * (columns + 1)
    }
    Mesh("markings", FlatArray.from(points.result()), triangles.result().toArray)
  }

  private def prepared(parts: ArraySeq[MeshPart]): Model =
    ModelImport.prepare(new Model(Node("ground", Placement.id, parts, ArraySeq.empty), ArraySeq.empty), ForkJoinPool.commonPool, ImportSettings(compress = false))
}


object MarkedGround {
  private val tiles = 12
  private val side = 48.0
  private val west = -288.0
  private val south = -48.0
  private val step = 12.0
  private val halfLine = 0.15
  private val halfSquare = 1.5

  def height(x: Double, z: Double): Double = {
    0.35 * Math.sin(2 * Math.PI * x / 70 + 0.4) + 0.5 * Math.sin(2 * Math.PI * z / 90) + 0.06 * Math.sin(2 * Math.PI * (x + z) / 23)
  }

  /** 1.2 m above the ground, looks along z */
  def driver(z: Double): Pga3dMotor = Pga3dTranslator.addVector(Pga3dVector(2.7, height(2.7, z) + 1.2, z)).toMotor

  val dark = new PlainEnvironment(Radiance(0, 0, 0), Radiance(0, 0, 0), DirectionalLight(Pga3dVector(0, 1, 0), Illuminance(0, 0, 0)))

  def box(using Arena): Model = Model(SolidMesh.box("box", Pga3dAABB(Pga3dPoint(-0.4, -0.1, -0.4), Pga3dPoint(0.4, 1, 0.4))),
    Material("box", baseColor = LinearColor.black, emission = LinearColor(0, 0, 1000)))

  def materialOf(name: String, state: MaterialState = MaterialState.Opaque, shift: Double = 0): Material = {
    Material(name, state, baseColor = LinearColor.black, roughness = 1,
      slot = MaterialSlot(if (shift == 0) name else "shifted", Map("shift" -> shift), Map.empty))
  }

  val types: ArraySeq[MaterialType[GroundPaint]] = {
    def typeOf(name: String, isMarking: Boolean, movement: VertexMovement | Null): MaterialType[GroundPaint] = {
      val surface =
        s"""Surface surface(SurfacePoint at, MaterialRow row, GroundPaint own) {
           |  Surface s = standardSurface(at, row);
           |  s.emission = 1000.0 * vec3(${if (isMarking) 1.0 else 0.0}, 0.001 * length(at.place - push.views.at[gl_ViewIndex].eye), 0.0);
           |  return s;
           |}""".stripMargin
      MaterialType(name, surface, movement)((slot, _) => GroundPaint(slot.numbers("shift").toFloat))
    }

    val shifting = VertexMovement("vec3 moved(VertexPoint at, GroundPaint own) { return mix(at.place, push.views.at[gl_ViewIndex].eye, own.shift); }", reach = 30)
    ArraySeq(typeOf("ground", isMarking = false, null), typeOf("marking", isMarking = true, null), typeOf("shifted", isMarking = true, shifting))
  }
}
