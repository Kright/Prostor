package me.kright.prostor.model

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import org.scalatest.funsuite.AnyFunSuite

import java.awt.Color
import java.awt.image.BufferedImage
import java.lang.foreign.Arena
import java.lang.foreign.ValueLayout.JAVA_BYTE
import java.nio.file.{Files, Path}
import scala.collection.immutable.ArraySeq
import scala.util.Using

class ReadmeSuite extends AnyFunSuite {
  test("the example runs") {
    Using.resource(Arena.ofShared()) { memory =>
      given Arena = memory
      val corners = Array(Pga3dPoint(-5, 0, -5), Pga3dPoint(-5, 0, 5), Pga3dPoint(5, 0, 5), Pga3dPoint(5, 0, -5))
      val uvs = Array(Uv(0, 0), Uv(0, 1), Uv(1, 1), Uv(1, 0))
      val floor = Mesh("floor", FlatArray.from(corners), triangles = Array(0, 1, 2, 0, 2, 3), uvs = FlatArray.from(uvs))
      val model = Model(floor, Material("wood", baseColor = LinearColor(0.4, 0.25, 0.1), roughness = 0.6))
      val triangles = model.root.parts(0).mesh.triangles(lod = 0)

      assert(triangles.size == 2)
      assert(floor.surface.normal(0) == Pga3dVector.y)
      assert(model.node("floor") eq model.root)
    }
  }

  def lantern(using Arena): Model = {
    val iron = Material("iron", baseColor = LinearColor(0.03, 0.035, 0.035), metallic = 0.6)
    val glow = Material("glow", emission = LinearColor(1, 1, 1))
    val lamp = Node("lamp", Placement.at(0, 3.9, 0), parts = ArraySeq(MeshPart(SolidMesh.sphere("bulb", radius = 0.15), glow)))
    Model(Node("lantern", children = ArraySeq(lamp), parts = ArraySeq(
      MeshPart(SolidMesh.box("foot", -0.2, 0, -0.2, 0.2, 0.3, 0.2), iron),
      MeshPart(SolidMesh.cone("post", radius = 0.07, toRadius = 0.04, y = 0.3, toY = 3.75), iron),
      MeshPart(SolidMesh.cone("hat", radius = 0.3, toRadius = 0, y = 4.05, toY = 4.25), iron))))
  }

  test("a model made of shapes stands on the ground, and its parts are where they are told to be") {
    val model = lantern(using Arena.ofAuto())
    assert(model.box.min.y == 0 && Math.abs(model.box.max.y - 4.25) < 1e-6)
    assert(model.node("lamp").place(Pga3dPoint(0, 0, 0)).y == 3.9 && model.notes.isEmpty)
  }

  def land(hills: HeightMap)(using Arena): Model = {
    val grass = LinearColor(0.08, 0.13, 0.03)
    val rock = LinearColor(0.21, 0.18, 0.15)
    val soil = Material("soil", roughness = 0.95)
    val tiles = hills.tiles("land").map(_.colored((place, normal) => if (normal.y > 0.85 && place.y < 200) grass else rock))
    Model(Node("land", parts = tiles.map(MeshPart(_, soil))))
  }

  test("a ground is green where it is level and low, and is one node") {
    val hills = HeightMap.around(half = 400, cell = 10)((x, _) => Math.max(0, 2 * x))
    val model = land(hills)(using Arena.ofAuto())
    assert(model.root.parts.size == 4 && model.box.max.y == 800)
    val mesh = model.root.parts(0).mesh
    assert(mesh.colors.nn.color(0).g > mesh.colors.nn.color(0).r && model.root.parts(1).mesh.colors.nn.color(64 / 4).r > 0.2)
  }

  def roundSign(side: Int)(using Arena): Image = {
    val picture = BufferedImage(side, side, BufferedImage.TYPE_INT_ARGB)
    val graphics = picture.createGraphics()
    graphics.setColor(Color.RED)
    graphics.fillOval(0, 0, side, side)
    graphics.dispose()
    RawImage("round sign", side, side)(picture.getRGB)
  }

  test("the image drawn by a program is that image") {
    roundSign(side = 64)(using Arena.ofAuto()) match {
      case sign: RawImage =>
        assert((sign.width, sign.height) == (64, 64))
        assert(texel(sign, 32, 32) == Vector(255, 0, 0, 255))
        assert(texel(sign, 0, 0) == Vector(0, 0, 0, 0))
      case other => fail(other.name)
    }
  }

  test("the examples that run are those of the README") {
    val listings = """(?s)(?:## Example|A program draws one:|makes a model of them:|draws its tiles:)\s+```scala\n(.*?)\n}\n```""".r
      .findAllMatchIn(Files.readString(Path.of("README.md"))).map(_.group(1).nn).toVector
    val source = Files.readString(Path.of("src/test/scala/me/kright/prostor/model/ReadmeSuite.scala"))
    assert(listings.size == 4)
    assert(listings.forall(listing => withoutIndents(source).contains(withoutIndents(listing))))
  }

  private def texel(image: RawImage, x: Int, y: Int): Vector[Int] =
    Vector.tabulate(4)(channel => image.texels.get(JAVA_BYTE, 4L * (y * image.width + x) + channel) & 0xFF)

  private def withoutIndents(text: String): String =
    text.linesIterator.map(_.trim).mkString("\n")
}
