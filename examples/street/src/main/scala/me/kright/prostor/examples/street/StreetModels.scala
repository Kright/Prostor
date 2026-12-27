package me.kright.prostor.examples.street

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.*

import java.awt.image.BufferedImage
import java.awt.{Color, Graphics2D, RenderingHints}
import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** The grounds of streets and what stands on them, made by numbers; textures are drawn by `java.awt`. */
object StreetModels {
  /** the road, its line, the pavements and the grass
   *
   * @param pavement its top over the road, metres
   * @param lawn     that of the grass
   * @param lawnTo   metres from the middle of the road */
  def ground(pieces: ArraySeq[StreetPiece], pavement: Double = 0.14, lawn: Double = 0.1, lawnTo: Double = 300)(using Arena): Model = {
    val (road, green) = (asphalt, grass)
    val stone = Material("stone", roughness = 0.9, diffuseRoughness = 0.6, baseColorMap = grain("stone", new Color(150, 146, 138), 8), uv = UvTransform(scale = Uv(0.5, 0.5)))
    val paint = Material("paint", baseColor = LinearColor(0.7, 0.7, 0.66), roughness = 0.6, diffuseRoughness = 0.9)
    val dash = SolidMesh.box("dash", -0.07, 0, 0, 0.07, 0.006, 3)
    val dashes = FlatArray.from(for (piece <- pieces; i <- 0 until (piece.length / 8).toInt) yield piece.at(8.0 * i))
    Model(Node("ground", children = ArraySeq(Node("line", parts = ArraySeq(MeshPart(dash, paint)), copies = dashes)),
      parts = pieces.flatMap(piece => ArraySeq(
        MeshPart(strip("road", piece, -3.8, 3.8, top = 0), road),
        MeshPart(strip("pavement", piece, 3.8, 7, pavement), stone),
        MeshPart(strip("pavement", piece, -7, -3.8, pavement), stone),
        MeshPart(strip("grass", piece, 7, lawnTo, lawn), green),
        MeshPart(strip("grass", piece, -lawnTo, -7, lawn), green)))))
  }

  /** a metre thick, from `x` to `toX` metres to the left of the middle of the road */
  private def strip(name: String, piece: StreetPiece, x: Double, toX: Double, top: Double)(using Arena): Mesh = {
    if (piece.turn == 0) {
      def level(y: Double): ArraySeq[Pga3dPoint] = ArraySeq((x, piece.length), (toX, piece.length), (toX, 0.0), (x, 0.0)).map((aside, along) => piece.at(along)(Pga3dPoint(aside, y, 0)))

      SolidMesh.between(name, from = level(-1), to = level(top))
    }
    else {
      // each corner twice, for a sharp edge
      val outline = ArraySeq((x, top), (toX, top), (toX, -1.0), (x, -1.0)).flatMap((aside, y) => Seq.fill(2)(Pga3dPoint(aside, y, 0)))
      val steps = Math.ceil(Math.abs(piece.turn) / Math.toRadians(4)).toInt
      SolidMesh.loft(name, ArraySeq.tabulate(steps + 1)(i => outline.map(piece.at(piece.length * i / steps)(_))))
    }
  }

  /** asphalt with grass around, its zero in the middle */
  def square(side: Double)(using Arena): Model = {
    def box(name: String, half: Double, top: Double, material: Material): MeshPart =
      MeshPart(SolidMesh.box(name, -half, -1, -half, half, top, half), material)

    Model(Node("square", parts = ArraySeq(box("asphalt", side / 2, top = 0, asphalt), box("grass", 300, top = -0.06, grass))))
  }

  /** its front looks along +z, its zero is in the middle of the front, on the ground
   *
   * @param windows in a row of the front */
  def house(windows: Int, floors: Int, wall: LinearColor)(using Arena): Model = {
    val half = windows * storey / 2
    val height = floors * storey
    val foot = plinth(windows)
    val walls = Material("walls", baseColor = wall, roughness = 1, diffuseRoughness = 0.5, metallic = 1, uv = UvTransform(offset = Uv(half / storey, 0), scale = Uv(1 / storey, 1 / storey)),
      baseColorMap = facade("facade", wall = new Color(236, 232, 226), frame = new Color(245, 245, 245), pane = new Color(38, 48, 58)),
      surfaceMap = facade("facade surface", wall = new Color(255, 240, 0), frame = new Color(255, 120, 0), pane = new Color(255, 14, 0)))
    val tiles = Material("tiles", baseColor = LinearColor(0.23, 0.07, 0.04), roughness = 0.8, diffuseRoughness = 0.5)

    def level(y: Double, overhang: Double): ArraySeq[Pga3dPoint] = ArraySeq(
      Pga3dPoint(-half - overhang, y, overhang),
      Pga3dPoint(half + overhang, y, overhang),
      Pga3dPoint(half + overhang, y, -depth - overhang),
      Pga3dPoint(-half - overhang, y, -depth - overhang))

    val eaves = SolidMesh.between("eaves", level(height, 0.35), level(height + 0.18, 0.4))
    val roof = SolidMesh.between("roof", level(height + 0.18, 0.4), level(height + 2.4, -3.8))
    val stone = Material("stone", baseColor = LinearColor(0.6, 0.58, 0.54), roughness = 0.9, diffuseRoughness = 0.6)
    Model(Node("house", parts = ArraySeq(
      MeshPart(SolidMesh.box("walls", -half, 0, -depth, half, height, 0), walls),
      MeshPart(SolidMesh.box("plinth", foot), stone),
      MeshPart(eaves, stone),
      MeshPart(roof, tiles))))
  }

  /** the foot of a [[house]], all of it that reaches the ground */
  def plinth(windows: Int): Pga3dAABB = {
    val half = windows * storey / 2
    Pga3dAABB(Pga3dPoint(-half - 0.06, 0, -depth - 0.06), Pga3dPoint(half + 0.06, 0.55, 0.06))
  }

  /** a trunk and squares of leaves around it */
  def tree(random: Random)(using Arena): Model = {
    def direction(): Pga3dVector = Pga3dVector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalizedByNorm

    val squares = ArraySeq.fill(320) {
      val outwards = direction()
      val inside = 1 - 0.55 * random.nextDouble() * random.nextDouble()
      val center = Pga3dPoint(outwards.x * 1.9 * inside, 4.6 + outwards.y * 2.2 * inside, outwards.z * 1.9 * inside)
      val along = direction() * 0.5
      val across = Pga3dVector.crossRightHanded(along, direction()).normalizedByNorm * 0.5
      (outwards, ArraySeq(center - along - across, center + along - across, center + along + across, center - along + across))
    }
    val crown = Mesh("crown",
      positions = FlatArray.from(squares.flatMap(_._2)),
      triangles = Array.tabulate(squares.size)(square => Array(0, 1, 2, 0, 2, 3).map(4 * square + _)).flatten,
      uvs = FlatArray.from(ArraySeq.fill(squares.size)(ArraySeq(Uv(0, 0), Uv(1, 0), Uv(1, 1), Uv(0, 1))).flatten),
      normals = FlatArray.from(squares.flatMap((outwards, _) => ArraySeq.fill(4)(outwards))))
    val bark = Material("bark", baseColor = LinearColor(0.1, 0.075, 0.055), roughness = 0.9, diffuseRoughness = 0.8)
    val leaves = Material("leaves", MaterialState.CutOut(0.5), doubleSided = true, roughness = 1, baseColorMap = twig(random),
      diffuseTransmission = 0.5, diffuseTransmissionColor = LinearColor(0.8, 1, 0.4))
    Model(Node("tree", parts = ArraySeq(
      MeshPart(SolidMesh.cone("trunk", radius = trunkRadius, toRadius = 0.07, y = 0, toY = 4.6, sides = 10), bark),
      MeshPart(crown, leaves))))
  }

  private def asphalt(using Arena): Material =
    Material("asphalt", roughness = 0.9, diffuseRoughness = 0.9, baseColorMap = grain("asphalt", new Color(88, 88, 92), 10), uv = UvTransform(scale = Uv(0.25, 0.25)))

  private def grass(using Arena): Material =
    Material("grass", roughness = 0.95, diffuseRoughness = 0.9, baseColorMap = grain("grass", new Color(88, 106, 52), 16), uv = UvTransform(scale = Uv(0.1, 0.1)))

  /** of a [[tree]], at the ground */
  val trunkRadius = 0.17
  /** of a [[house]] */
  private val depth = 9.0
  /** metres of a floor, and of a window with the wall around it */
  private val storey = 3.0

  private def facade(name: String, wall: Color, frame: Color, pane: Color)(using Arena): Texture = drawn(name, side = 256, Wrap.Repeat) { graphics =>
    graphics.setColor(wall)
    graphics.fillRect(0, 0, 256, 256)
    graphics.setColor(frame)
    graphics.fillRect(74, 56, 108, 142)
    graphics.fillRect(66, 198, 124, 10)
    graphics.setColor(pane)
    for (x <- Seq(82, 131); (y, height) <- Seq(64 -> 40, 110 -> 80)) graphics.fillRect(x, y, 43, height)
  }

  /** On nothing. The colour is what a leaf sends back and lets through together, 0.10, 0.20 and 0.07 on the mean. */
  private def twig(random: Random)(using Arena): Texture = drawn("leaves", side = 256, Wrap.Clamp) { graphics =>
    for (_ <- 0 until 26) {
      val turned = graphics.create().asInstanceOf[Graphics2D]
      turned.translate(random.between(45, 211), random.between(45, 211))
      turned.rotate(random.nextDouble() * 2 * Math.PI)
      turned.setColor(new Color(70 + random.nextInt(40), 100 + random.nextInt(50), 62 + random.nextInt(20)))
      turned.fillOval(-36, -13, 72, 26)
    }
  }

  private def drawn(name: String, side: Int, wrap: Wrap)(draw: Graphics2D => Unit)(using Arena): Texture = {
    val image = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB)
    val graphics = image.createGraphics()
    graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    draw(graphics)
    graphics.dispose()
    new Texture(RawImage(name, side, side)(image.getRGB(_, _)), wrap, wrap, smooth = true)
  }

  /** a colour in patches of all sizes, which repeats without a seam */
  private def grain(name: String, color: Color, contrast: Double)(using Arena): Texture = {
    val side = 256
    val random = new Random(9)
    val waves = ArraySeq.fill(60)((random.between(-20, 21), random.between(1, 21), random.nextDouble() * 2 * Math.PI))
    val image = RawImage(name, side, side) { (x, y) =>
      val wave = waves.map((u, v, phase) => Math.sin(2 * Math.PI * (u * x + v * y) / side + phase) / Math.hypot(u, v)).sum
      val more = (contrast * (wave + random.nextGaussian() * 0.4)).toInt

      def of(channel: Int): Int = Math.clamp(channel + more, 0, 255)

      0xff << 24 | of(color.getRed) << 16 | of(color.getGreen) << 8 | of(color.getBlue)
    }
    new Texture(image, Wrap.Repeat, Wrap.Repeat, smooth = true)
  }
}
