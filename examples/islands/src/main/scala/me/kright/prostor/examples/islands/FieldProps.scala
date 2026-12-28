package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.model.*
import me.kright.prostor.nature.Noise

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** What lies and stands on an airfield, made by numbers. */
object FieldProps {
  private val paint = Material("white paint", baseColor = LinearColor(0.62, 0.62, 0.58), roughness = 0.7, diffuseRoughness = 0.9)
  private val iron = Material("iron", baseColor = LinearColor(0.05, 0.055, 0.055), metallic = 0.4, roughness = 0.6)
  private val glow = Material("glow", baseColor = LinearColor(0.7, 0.7, 0.7), emission = LinearColor(1, 1, 1))

  /** The strip along z and the way to the hangars on its left, 2 cm over the land. */
  def strip(runway: Runway)(using Arena): Model = {
    val (half, end) = (runway.width / 2, runway.length / 2)
    val concrete = Material("concrete", roughness = 0.9, diffuseRoughness = 0.9, baseColorMap = new Texture(slabs, Wrap.Repeat, Wrap.Repeat, smooth = true), uv = UvTransform(scale = Uv(1.0 / 48, 1.0 / 48)))

    def slab(name: String, x: Double, z: Double, toX: Double, toZ: Double): MeshPart = MeshPart(SolidMesh.box(name, x, -0.6, z, toX, 0.02, toZ), concrete)

    val sides = for (side <- ArraySeq(-1, 1)) yield mark(side * (half - 0.8), -end + 3, 0.5, runway.length - 6)
    val dashes = for (i <- ArraySeq.from(0 until ((runway.length - 180) / 40).toInt)) yield mark(0, -end + 95 + 40 * i, 0.6, 20)
    // for who comes from the other side the same is turned round
    val numbers = ArraySeq(runway.yaw + Math.PI, runway.yaw).map(yaw => Math.floorMod(Math.round(Math.toDegrees(yaw) / 10), 36).toInt)
    val ends = for ((number, turn) <- numbers.zip(ArraySeq(0.0, Math.PI)); mesh <- threshold(-end, number)) yield mesh.transformed(Placement.at(0, 0, 0, yaw = turn).toMatrix)
    Model(Node("strip", parts = ArraySeq(slab("strip", -half, -end, half, end), slab("taxiway", half, -300, 52, -286), slab("apron", 52, -350, 118, -236),
      MeshPart(Mesh.joined("marks", (sides ++ dashes ++ ends)*), paint))))
  }

  /** bars, the number and two blocks where one touches down
   *
   * @param z of the end of the strip */
  private def threshold(z: Double, number: Int)(using Arena): ArraySeq[Mesh] = {
    val bars = for (i <- ArraySeq.from(-5 to 5) if i != 0) yield mark(2.9 * i, z + 8, 1.7, 26)
    val blocks = for (side <- ArraySeq(-1, 1)) yield mark(side * 7, z + FieldPilot.touch - 20, 3, 40)
    bars ++ blocks ++ digit(number / 10, 3.2, z + 44) ++ digit(number % 10, -3.2, z + 44)
  }

  /** of seven strokes, 10 m high for who comes along +z
   *
   * @param x its middle, the left is above 0 */
  private def digit(number: Int, x: Double, z: Double)(using Arena): ArraySeq[Mesh] = {
    val strokes = ArraySeq("abcdef", "bc", "abged", "abgcd", "fgbc", "afgcd", "afgedc", "abc", "abcdefg", "abcdfg")(number)
    ArraySeq.from(strokes.map {
      case 'a' => mark(x, z + 9, 4, 1)
      case 'g' => mark(x, z + 4.5, 4, 1)
      case 'd' => mark(x, z, 4, 1)
      case 'f' => mark(x + 1.5, z + 4.5, 1, 5.5)
      case 'b' => mark(x - 1.5, z + 4.5, 1, 5.5)
      case 'e' => mark(x + 1.5, z, 1, 5.5)
      case _ => mark(x - 1.5, z, 1, 5.5)
    })
  }

  /** @param x of its middle
   *  @param z of its beginning */
  private def mark(x: Double, z: Double, width: Double, length: Double)(using Arena): Mesh = SolidMesh.box("mark", x - width / 2, 0, z, x + width / 2, 0.035, z + length)

  /** 48 m of concrete, in slabs of 6 m that are not quite alike */
  private def slabs(using Arena): RawImage = {
    val side = 1024
    val cells = 8
    RawImage("concrete", side, side) { (x, y) =>
      val (u, v) = (x.toDouble * cells / side, y.toDouble * cells / side)
      val toJoint = Math.min(Math.min(u % 1, 1 - u % 1), Math.min(v % 1, 1 - v % 1)) * 6
      val slab = 0.05 * Noise.value(Math.floor(u) * 5.3, Math.floor(v) * 7.7)
      val spots = 0.10 * Noise.octaves(u, v, 5, period = cells) + 0.05 * Noise.value(x / 2.0, y / 2.0, period = side / 2)
      val light = 0.21 * (1 + slab + spots) * (if (toJoint < 0.05) 0.45 else 1)
      GroundColor(light, 0.97 * light, 0.9 * light).argb
    }
  }

  /** its front looks along +z, its zero is in the middle of the front, on the ground; "lamp" hangs under the roof */
  def hangar(wall: LinearColor)(using Arena): Model = {
    val (half, height, deep) = (13.0, 8.5, 22.0)
    val sheets = Material("sheets", doubleSided = true, baseColor = wall, roughness = 0.6, metallic = 0.2)
    val arch = ArraySeq.tabulate(13) { i =>
      val angle = Math.PI * i / 12
      Pga3dPoint(half * Math.cos(angle), height * Math.pow(Math.sin(angle), 0.75), 0)
    }

    def at(point: Pga3dPoint, z: Double): Pga3dPoint = point.copy(z = z)

    // what is over the doors goes along the arch too
    val lintel = arch.filter(_.y >= 5.4)
    val roof = arch.indices.tail.map(i => SolidMesh.pane("roof", at(arch(i - 1), 0), at(arch(i - 1), -deep), at(arch(i), -deep), at(arch(i), 0)))
    val back = SolidMesh.pane("back", arch.map(at(_, -deep)).reverse*)
    val front = SolidMesh.pane("lintel", (ArraySeq(Pga3dPoint(-lintel(0).x, 5.4, 0), Pga3dPoint(lintel(0).x, 5.4, 0)) ++ lintel)*)
    val ribs = for (z <- ArraySeq(-0.1, -7.3, -14.6, -21.9); i <- arch.indices.tail) yield SolidMesh.bar("rib", at(arch(i - 1), z), at(arch(i), z), 0.3)
    val doors = for (side <- ArraySeq(-1, 1)) yield SolidMesh.box("door", Math.min(side * 7.6, side * 11.6), 0, 0.1, Math.max(side * 7.6, side * 11.6), 5.6, 0.3)
    val lamp = Node("lamp", Placement.at(0, 7.4, -9, pitch = -Math.PI / 2), parts = ArraySeq(MeshPart(SolidMesh.sphere("bulb", radius = 0.2, rings = 8), glow)))
    Model(Node("hangar", children = ArraySeq(lamp), parts = ArraySeq(MeshPart(Mesh.joined("shell", (roof.to(ArraySeq) :+ back :+ front)*), sheets), MeshPart(Mesh.joined("ribs", ribs*), iron),
      MeshPart(Mesh.joined("doors", doors*), Material("doors", baseColor = LinearColor(0.12, 0.13, 0.12), roughness = 0.7)))))
  }

  /** a cabin of glass over the field, whose "window" glows at night */
  def tower(using Arena): Model = {
    val walls = Material("walls", baseColor = LinearColor(0.62, 0.60, 0.54), roughness = 0.95, diffuseRoughness = 0.5)
    val red = Material("red paint", baseColor = LinearColor(0.42, 0.04, 0.025), roughness = 0.6)
    val pane = Material("window", baseColor = LinearColor(0.03, 0.035, 0.04), roughness = 0.1, emission = LinearColor(1.0, 0.75, 0.45))

    def square(y: Double, half: Double): ArraySeq[Pga3dPoint] = ArraySeq(Pga3dPoint(-half, y, half), Pga3dPoint(half, y, half), Pga3dPoint(half, y, -half), Pga3dPoint(-half, y, -half))

    Model(Node("tower", parts = ArraySeq(MeshPart(SolidMesh.box("walls", -2.4, -1, -2.4, 2.4, 7, 2.4), walls), MeshPart(SolidMesh.between("windows", square(7.5, 2.5), square(9.6, 3.0)), pane),
      MeshPart(SolidMesh.box("floor", -3.2, 7, -3.2, 3.2, 7.5, 3.2), red), MeshPart(SolidMesh.between("roof", square(9.6, 3.5), square(10.4, 2.6)), red),
      MeshPart(SolidMesh.box("door", -0.5, 0, 2.38, 0.5, 2.1, 2.45), red), MeshPart(SolidMesh.cone("mast", 0.06, 0.03, 10.4, 15, sides = 6), iron))))
  }

  def drum(using Arena): Model =
    Model(SolidMesh.cone("drum", radius = 0.3, toRadius = 0.3, y = 0, toY = 0.9, sides = 16), Material("drum", baseColor = LinearColor(0.10, 0.14, 0.05), roughness = 0.5, metallic = 0.3))

  /** low, for a wheel to pass over; it shines from the node "lamp" */
  def groundLamp(using Arena): Model = {
    val lamp = Node("lamp", Placement.at(0, 0.32, 0), parts = ArraySeq(MeshPart(SolidMesh.sphere("bulb", radius = 0.09, rings = 6), glow)))
    Model(Node("ground lamp", children = ArraySeq(lamp), parts = ArraySeq(MeshPart(SolidMesh.cone("post", radius = 0.1, toRadius = 0.05, y = -0.3, toY = 0.26, sides = 8), iron))))
  }

  /** Four lamps in a row that tell who comes along −z how high to be: nodes "0" to "3", the first is the outer one. */
  def slopeLamps(using Arena): Model = {
    val boxes = for (i <- ArraySeq.from(0 until 4)) yield MeshPart(SolidMesh.box("box", 5 * (i - 1.5) - 0.5, -0.3, -0.7, 5 * (i - 1.5) + 0.5, 0.75, 0.5), iron)
    val lamps = for (i <- ArraySeq.from(0 until 4)) yield
      Node(s"$i", Placement.at(5 * (i - 1.5), 0.5, 0.53), parts = ArraySeq(MeshPart(SolidMesh.sphere("lens", radius = 0.16, rings = 6), glow)))
    Model(Node("slope lamps", children = lamps, parts = boxes))
  }

  /** its node "sock" flies along +z */
  def windsock(using Arena): Model = {
    val orange = Material("orange cloth", doubleSided = true, baseColor = LinearColor(0.75, 0.16, 0.02), roughness = 0.9, diffuseRoughness = 0.5)
    val white = Material("white cloth", doubleSided = true, baseColor = LinearColor(0.7, 0.7, 0.66), roughness = 0.9, diffuseRoughness = 0.5)

    /** the lower the farther: it is heavier than this wind */
    def ring(i: Int): ArraySeq[Pga3dPoint] = ArraySeq.tabulate(12) { k =>
      val (angle, radius) = (2 * Math.PI * k / 12, 0.45 - 0.05 * i)
      Pga3dPoint(radius * Math.cos(angle), radius * Math.sin(angle) - 0.03 * i * i, 0.3 + 0.7 * i)
    }

    val bands = for (i <- ArraySeq.from(0 until 5)) yield MeshPart(SolidMesh.loft("band", ArraySeq(ring(i), ring(i + 1))), if (i % 2 == 0) orange else white)
    Model(Node("windsock", children = ArraySeq(Node("sock", Placement.at(0, 6, 0), parts = bands)), parts = ArraySeq(MeshPart(SolidMesh.cone("mast", 0.08, 0.05, -0.5, 6.4, sides = 8), paint))))
  }
}
