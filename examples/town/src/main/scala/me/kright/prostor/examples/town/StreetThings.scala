package me.kright.prostor.examples.town

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.model.*

import java.awt.image.BufferedImage
import java.awt.{Color, Graphics2D, RenderingHints}
import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** Models of what stands in the streets, each at many places. Zero is on the ground, but for the lantern of a wall: there it is on the wall. */
object StreetThings {
  /** the node of the glass, from whose middle the light comes */
  val lamp = "lamp"
  val iron = Coat(LinearColor(0.022, 0.032, 0.028), Finish.Paint)
  private val wood = Coat(LinearColor(0.16, 0.075, 0.035), Finish.Paint)

  private def painted: Material = Material("painted", roughness = 0.45)

  private def head(y: Double, out: Double, to: Surfaces)(using Arena): Node = {
    val foot = Pga3dPoint(0, y, out)
    to.turned(iron, foot, sides = 6)((0, -0.02), (0.06, -0.02), (0.07, 0.02), (0, 0.02))
    to.turned(iron, foot, sides = 6)((0, 0.5), (0.27, 0.5), (0.27, 0.54), (0.17, 0.66), (0.09, 0.72), (0.05, 0.86), (0, 0.95))
    for (i <- 0 until 6; angle = 2 * Math.PI * (i + 0.5) / 6; way = Pga3dVector(Math.sin(angle), 0, Math.cos(angle))) {
      val wall = new Wall(foot + way * 0.13 - Pga3dVector(way.z, 0, -way.x) * 0.01, foot + way * 0.13 + Pga3dVector(way.z, 0, -way.x) * 0.01)
      val lean = 0.12
      to.face(iron, wall.at(0, 0.03, 0.01), wall.at(0.02, 0.03, 0.01), wall.at(0.02, 0.5, lean), wall.at(0, 0.5, lean))
    }
    val glass = new Surfaces
    glass.turned(iron.copy(color = LinearColor.white), Pga3dPoint(0, -0.21, 0), sides = 6)((0.115, 0), (0.225, 0.46))
    Node(lamp, Placement.at(0, y + 0.24, out), parts = ArraySeq(MeshPart(glass.mesh("glass"), Material("glass", emission = LinearColor(1, 1, 1), roughness = 0.4))))
  }

  /** of a pavement, 4.4 m high */
  def lantern(using Arena): Model = {
    val post = new Surfaces
    post.turned(iron, Pga3dPoint(0, 0, 0), sides = 12)((0.24, 0), (0.24, 0.12), (0.17, 0.2), (0.15, 0.7), (0.19, 0.76), (0.1, 0.9), (0.075, 1.4), (0.095, 1.45), (0.065, 1.55), (0.045, 3.2), (0.09, 3.27), (0.045, 3.36), (0.05, 3.5))
    val glass = head(y = 3.52, out = 0, post)
    post.turned(iron, Pga3dPoint(0, 0, 0), sides = 6)((0.045, 3.4), (0.05, 3.51))
    for (side <- Seq(-1, 1)) post.turned(iron, Pga3dPoint(side * 0.27, 3.12, 0), sides = 6)((0, 0), (0.02, 0.01), (0.02, 0.05), (0, 0.06))
    Model(Node("lantern", children = ArraySeq(glass), parts = ArraySeq(MeshPart(post.mesh("post"), painted), MeshPart(SolidMesh.bar("arm", Pga3dPoint(-0.28, 3.15, 0), Pga3dPoint(0.28, 3.15, 0), thickness = 0.03), painted.copy(name = "arm", baseColor = iron.color)))))
  }

  /** on an arm out of a wall, which looks along +z */
  def wallLantern(using Arena): Model = {
    val arm = new Surfaces
    val glass = head(y = 0, out = 0.95, arm)
    val dark = painted.copy(name = "arm", baseColor = iron.color)
    Model(Node("wall lantern", children = ArraySeq(glass), parts = ArraySeq(
      MeshPart(arm.mesh("head"), painted),
      MeshPart(SolidMesh.bar("arm", Pga3dPoint(0, 1.08, 0), Pga3dPoint(0, 1.08, 1.0), thickness = 0.04), dark),
      MeshPart(SolidMesh.bar("strut", Pga3dPoint(0, 0.55, 0), Pga3dPoint(0, 1.06, 0.7), thickness = 0.03), dark),
      MeshPart(SolidMesh.bar("hanger", Pga3dPoint(0, 0.9, 0.95), Pga3dPoint(0, 1.08, 0.95), thickness = 0.03), dark))))
  }

  /** a hood on an arm, that shines down before a shop */
  def shopLamp(using Arena): Model = {
    val hood = new Surfaces
    hood.turned(iron, Pga3dPoint(0, 0, 0), sides = 10)((0.13, -0.02), (0.05, 0.1), (0.02, 0.14), (0, 0.14))
    val glow = Material("glass", emission = LinearColor(1, 1, 1))
    val bulb = Node(lamp, Placement.at(0, -0.02, 0, pitch = -Math.PI / 2), parts = ArraySeq(MeshPart(SolidMesh.sphere("bulb", radius = 0.045, rings = 8), glow)))
    Model(Node("shop lamp", children = ArraySeq(bulb), parts = ArraySeq(MeshPart(hood.mesh("hood"), painted),
      MeshPart(SolidMesh.bar("arm", Pga3dPoint(0, 0.13, 0), Pga3dPoint(0, 0.25, -0.5), thickness = 0.02), painted.copy(name = "arm", baseColor = iron.color)))))
  }

  /** a table, three chairs and a parasol */
  def cafe(cloth: LinearColor)(using Arena): Model = {
    val (things, shade) = (tableAndChairs, new Surfaces)
    things.turned(iron, Pga3dPoint(0, 0, 0), sides = 12)((0.02, 0.75), (0.02, 2.5), (0, 2.55))
    shade.turned(Coat(cloth, Finish.Paint), Pga3dPoint(0, 0, 0), sides = 8)((1.5, 2.02), (1.46, 2.2), (0, 2.62))
    Model(Node("cafe", parts = ArraySeq(MeshPart(things.mesh("table"), painted),
      MeshPart(shade.mesh("parasol"), Material("parasol", doubleSided = true, roughness = 0.9, diffuseTransmission = 0.4)))))
  }

  def table(using Arena): Model = Model(Node("table", parts = ArraySeq(MeshPart(tableAndChairs.mesh("table"), painted))))

  private def tableAndChairs: Surfaces = {
    val things = new Surfaces
    things.turned(iron, Pga3dPoint(0, 0, 0), sides = 12)((0.28, 0), (0.28, 0.03), (0.03, 0.06), (0.03, 0.7), (0.42, 0.72), (0.42, 0.75), (0, 0.75))
    for (i <- 0 until 3; angle = 0.4 + 2 * Math.PI * i / 3; way = Pga3dVector(Math.sin(angle), 0, Math.cos(angle))) {
      val across = Pga3dVector(way.z, 0, -way.x)
      val middle = Pga3dPoint(0, 0, 0) + way * 0.85
      // the back of the chair is farther from the table
      val chair = new Wall(middle - across * 0.2 + way * 0.2, middle + across * 0.2 + way * 0.2)
      things.box(wood, chair, 0, 0.4, 0.43, 0.47, -0.4, 0)
      things.box(wood, chair, 0, 0.4, 0.62, 0.88, -0.03, 0)
      things.face(wood, chair.at(0.4, 0.62, -0.03), chair.at(0, 0.62, -0.03), chair.at(0, 0.88, -0.03), chair.at(0.4, 0.88, -0.03))
      for (u <- Seq(0.01, 0.36); out <- Seq(-0.39, -0.03)) things.box(iron, chair, u, u + 0.03, 0, if (out == -0.03) 0.88 else 0.43, out, out + 0.03)
    }
    things
  }

  /** seen from its right side by who looks along -z, 1.7 m long */
  def bicycle(paint: LinearColor)(using Arena): Model = {
    val surfaces = new Surfaces
    val (frame, black) = (Coat(paint, Finish.Paint), Coat(LinearColor(0.02, 0.02, 0.02), Finish.Iron))

    def at(x: Double, y: Double, z: Double = 0): Pga3dPoint = Pga3dPoint(x, y, z)

    val (back, front, pedals, seat, head) = (at(-0.52, 0.34), at(0.52, 0.34), at(-0.08, 0.3), at(-0.22, 0.8), at(0.36, 0.82))
    for (hub <- Seq(back, front); i <- 0 until 14; (a, b) = (i * Math.PI / 7, (i + 1) * Math.PI / 7)) {
      def rim(angle: Double): Pga3dPoint = hub + Pga3dVector(0.33 * Math.sin(angle), 0.33 * Math.cos(angle), 0)

      surfaces.bar(black, rim(a), rim(b), 0.034)
      if (i % 2 == 0) surfaces.bar(Coat(LinearColor(0.3, 0.3, 0.3), Finish.Iron), hub, rim(a), 0.006)
    }
    for ((from, to) <- Seq((back, pedals), (back, seat), (pedals, seat), (pedals, head), (seat, head), (head, front))) surfaces.bar(frame, from, to, 0.03)
    for ((from, to) <- Seq((head, at(0.33, 0.98)), (at(0.33, 0.98, -0.27), at(0.33, 0.98, 0.27)), (at(0.33, 0.98, -0.27), at(0.18, 1, -0.29)), (at(0.33, 0.98, 0.27), at(0.18, 1, 0.29)),
      (seat, at(-0.25, 0.9)), (at(-0.14, 0.14, -0.1), at(-0.02, 0.46, 0.1)))) surfaces.bar(black, from, to, 0.024)
    surfaces.bar(Coat(LinearColor(0.12, 0.05, 0.02), Finish.Paint), at(-0.38, 0.93), at(-0.12, 0.92), 0.09)
    Model(Node("bicycle", parts = ArraySeq(MeshPart(surfaces.mesh("bicycle"), painted))))
  }

  def bench(using Arena): Model = {
    val surfaces = new Surfaces
    val front = new Wall(Pga3dPoint(-0.9, 0, 0.25), Pga3dPoint(0.9, 0, 0.25))
    for (i <- 0 until 4) surfaces.box(wood, front, 0, 1.8, 0.43, 0.47, -0.11 * i - 0.09, -0.11 * i)
    for (i <- 0 until 3; back = new Wall(front.at(1.8, 0, -0.49 - 0.03 * i), front.at(0, 0, -0.49 - 0.03 * i))) {
      surfaces.box(wood, front, 0, 1.8, 0.56 + 0.13 * i, 0.66 + 0.13 * i, -0.49 - 0.03 * i, -0.46 - 0.03 * i)
      surfaces.face(wood, back.at(0, 0.56 + 0.13 * i), back.at(1.8, 0.56 + 0.13 * i), back.at(1.8, 0.66 + 0.13 * i), back.at(0, 0.66 + 0.13 * i))
    }
    for (u <- Seq(0.2, 1.55)) {
      surfaces.box(iron, front, u, u + 0.05, 0, 0.43, -0.5, -0.02)
      surfaces.box(iron, front, u, u + 0.05, 0.43, 0.95, -0.6, -0.53)
    }
    Model(Node("bench", parts = ArraySeq(MeshPart(surfaces.mesh("bench"), painted))))
  }

  /** a tub with a clipped bush */
  def tub(using Arena): Model = {
    val surfaces = new Surfaces
    surfaces.turned(Coat(LinearColor(0.35, 0.15, 0.08), Finish.Paint), Pga3dPoint(0, 0, 0), sides = 16)((0.28, 0), (0.38, 0.5), (0.42, 0.5), (0.42, 0.58), (0.35, 0.58), (0.35, 0.5), (0, 0.5))
    Model(Node("tub", parts = ArraySeq(MeshPart(surfaces.mesh("tub"), painted), MeshPart(crown(new Random(5), ArraySeq((Pga3dPoint(0, 1.05, 0), 0.5)), (260, 0.2) -> 0.0, (60, 0.42) -> 0.03), leaves(new Random(6))))))
  }

  /** a lime tree of 9 m */
  def tree(random: Random)(using Arena): Model = {
    val bark = Material("bark", baseColor = LinearColor(0.10, 0.08, 0.06), roughness = 0.95, diffuseRoughness = 0.8)
    val balls = ArraySeq((Pga3dPoint(0, 5.9, 0), 2.1), (Pga3dPoint(0, 7.6, 0), 1.4)) ++ ArraySeq.tabulate(8) { i =>
      val angle = 2 * Math.PI * (i + 0.4 * random.nextDouble()) / 8
      val away = random.between(1.3, 1.9)
      (Pga3dPoint(away * Math.sin(angle), 4.2 + (i % 3) * 1.1 + random.nextDouble() * 0.5, away * Math.cos(angle)), random.between(1.0, 1.35))
    }
    val branches = for ((middle, _) <- balls.drop(2)) yield MeshPart(SolidMesh.bar("branch", Pga3dPoint(0, 2.3, 0), middle, thickness = 0.09), bark)
    Model(Node("tree", parts = ArraySeq(
      MeshPart(SolidMesh.cone("trunk", radius = trunk, toRadius = 0.07, y = 0, toY = 6, sides = 10), bark),
      MeshPart(crown(random, balls, (900, 0.62) -> 0.0, (300, 1.05) -> 0.045, (90, 1.9) -> 0.14), leaves(random))) ++ branches))
  }

  /** metres, of a [[tree]] */
  val trunk = 0.19

  /** @param versions how many squares of leaves and how large, and from which error in metres on: an import that is to find them by itself takes seconds */
  private def crown(random: Random, balls: ArraySeq[(Pga3dPoint, Double)], versions: ((Int, Double), Double)*)(using Arena): Mesh =
    Mesh.ofVersions("crown", versions.map { case ((cards, card), error) => crown(random, balls, cards, card) -> error }*)

  /** squares of leaves on balls; darker inside, where little light comes */
  private def crown(random: Random, balls: ArraySeq[(Pga3dPoint, Double)], cards: Int, card: Double)(using Arena): Mesh = {
    def direction(): Pga3dVector = Pga3dVector(random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalizedByNorm

    val all = balls.map(_._1.toVectorUnsafe).reduce(_ + _) * (1.0 / balls.size)
    val area = balls.map(ball => ball._2 * ball._2).sum
    val squares = for ((middle, radius) <- balls; _ <- 0 until (cards * radius * radius / area).toInt) yield {
      val outwards = direction()
      val depth = random.nextDouble() * random.nextDouble()
      val center = middle + outwards * (radius * (1 - 0.6 * depth))
      val along = (direction() + outwards * -0.3).normalizedByNorm * (card / 2)
      val across = Pga3dVector.crossRightHanded(along, direction()).normalizedByNorm * (card / 2)
      val normal = (outwards * 0.6 + (center.toVectorUnsafe - all).normalizedByNorm * 0.8 + Pga3dVector(0, 0.25, 0)).normalizedByNorm
      val light = (1 - 0.55 * depth) * (0.72 + 0.28 * outwards.y) * random.between(0.85, 1.1)
      (corners = ArraySeq(center - along - across, center + along - across, center + along + across, center - along + across), normal = normal, light = Math.clamp(light, 0.2, 1.0))
    }
    val made = Mesh("crown",
      positions = FlatArray.from(squares.flatMap(_.corners)),
      triangles = Array.tabulate(squares.size)(square => Array(0, 1, 2, 0, 2, 3).map(4 * square + _)).flatten,
      uvs = FlatArray.from(ArraySeq.fill(squares.size)(ArraySeq(Uv(0, 0), Uv(1, 0), Uv(1, 1), Uv(0, 1))).flatten),
      normals = FlatArray.from(squares.flatMap(square => ArraySeq.fill(4)(square.normal))))
    val colors = ColorStream.allocate(made.positions.size)
    for ((square, i) <- squares.zipWithIndex; corner <- 0 until 4) colors.set(4 * i + corner, LinearColor(square.light, square.light, square.light), alpha = 1)
    new Mesh("crown", made.positions, made.surface, hasTangents = false, colors, made.indices, made.lods)
  }

  private def leaves(random: Random)(using Arena): Material = {
    val side = 256
    val image = new BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB)
    val graphics = image.createGraphics()
    graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    for (_ <- 0 until 58) {
      val turned = graphics.create().asInstanceOf[Graphics2D]
      turned.translate(random.between(26, 230), random.between(26, 230))
      turned.rotate(random.nextDouble() * 2 * Math.PI)
      turned.setColor(new Color(66 + random.nextInt(38), 92 + random.nextInt(46), 44 + random.nextInt(18)))
      turned.fillOval(-24, -13, 48, 26)
    }
    graphics.dispose()
    Material("leaves", MaterialState.CutOut(0.5), doubleSided = true, roughness = 0.8, specular = 0.4,
      baseColorMap = new Texture(RawImage("lime leaves", side, side)(image.getRGB), Wrap.Clamp, Wrap.Clamp, smooth = true),
      diffuseTransmission = 0.45, diffuseTransmissionColor = LinearColor(0.85, 1, 0.4))
  }
}
