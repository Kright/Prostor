package me.kright.prostor.bench

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.AppEye
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.examples.street.StreetModels
import me.kright.prostor.model.*

import java.awt.geom.Path2D
import java.awt.image.BufferedImage
import java.awt.{BasicStroke, Color, Graphics2D, RenderingHints}
import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** A meadow and a wood of upright cards as games have them: each there twice, once for a side, with normals that look up. */
object CardScenes {
  private def picture(name: String)(draw: Graphics2D => Unit)(using Arena): Texture = {
    val image = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB)
    val graphics = image.createGraphics()
    graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
    draw(graphics)
    graphics.dispose()
    new Texture(RawImage(name, 256, 256)(image.getRGB(_, _)), Wrap.Clamp, Wrap.Clamp, smooth = true)
  }

  def blades(using Arena): Texture = picture("blades") { graphics =>
    val random = new Random(5)
    for (_ <- 0 until 70) {
      graphics.setColor(new Color(80 + random.nextInt(50), 115 + random.nextInt(50), 40 + random.nextInt(20)))
      graphics.setStroke(new BasicStroke(random.between(3f, 7f), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND))
      val foot = random.between(30, 226)
      val blade = new Path2D.Double
      blade.moveTo(foot, 256)
      blade.quadTo(foot, 130, foot + random.between(-60, 61), random.between(15, 140))
      graphics.draw(blade)
    }
  }

  def needles(using Arena): Texture = picture("needles") { graphics =>
    val random = new Random(6)
    graphics.setColor(new Color(70, 55, 40))
    graphics.fillRect(124, 30, 8, 226)
    for (row <- 0 until 60; side <- Seq(-1, 1)) {
      val y = 8 + 3.8 * row
      val length = (6 + 1.75 * row) * random.between(0.7, 1.0)
      graphics.setColor(new Color(45 + random.nextInt(30), 75 + random.nextInt(35), 40 + random.nextInt(20)))
      graphics.setStroke(new BasicStroke(6, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND))
      graphics.draw(new java.awt.geom.Line2D.Double(128, y, 128 + side * length, y + 0.28 * length))
    }
  }

  def cards(name: String, count: Int, width: Double, height: Double, material: Material)(using Arena): Model = {
    val sides = for (i <- 0 until count; isTurned <- Seq(false, true)) yield {
      val turn = Math.PI * i / count
      val along = Pga3dVector(Math.cos(turn), 0, Math.sin(turn)) * (width / 2)
      val foot = Pga3dPoint(0, 0, 0)
      val high = Pga3dVector(0, height, 0)
      val corners = ArraySeq((foot - along, Uv(0, 1)), (foot + along, Uv(1, 1)), (foot + along + high, Uv(1, 0)), (foot - along + high, Uv(0, 0)))
      if (isTurned) corners.reverse else corners
    }
    val corners = ArraySeq.from(sides.flatten)
    Model(Mesh(name, FlatArray.from(corners.map(_._1)), triangles = Array.tabulate(sides.size)(i => Array(0, 1, 2, 0, 2, 3).map(4 * i + _)).flatten,
      uvs = FlatArray.from(corners.map(_._2)), normals = FlatArray.from(corners.map(_ => Pga3dVector(0, 1, 0)))), material)
  }

  def thin(name: String, map: Arena ?=> Texture)(using Arena): Material =
    Material(name, MaterialState.CutOut(0.5), roughness = 1, specular = 0.2, diffuseTransmission = 0.3, baseColor = LinearColor(1.4, 1.4, 1.4), baseColorMap = map)

  /** @param isTowardsSun else it stands behind the eye */
  private def wood(name: String, shows: String, isTowardsSun: Boolean, isTimed: Boolean): BenchScene =
    new BenchScene(name, shows, width = 1280, height = 800, isTimed = isTimed, environment = _ => BenchSky(height = 0.22, aside = if (isTowardsSun) 0.35 else 0.35 + Math.PI))((app, _) => {
      val random = new Random(11)
      app.build("ground")(Model(SolidMesh.box("ground", -400, -1, -400, 400, 0, 400), Material("ground", baseColor = LinearColor(0.09, 0.13, 0.04), roughness = 1, diffuseRoughness = 0.8)))

      def strewn(count: Int, near: Double, far: Double, aside: Double, from: Double, to: Double): FlatArray[Placement] = FlatArray.from(ArraySeq.fill(count)(
        Placement.at(random.between(-aside, aside), 0, random.between(near, far), yaw = random.between(0, 2 * Math.PI), scale = random.between(from, to))))

      app.build("tufts", strewn(6000, near = 3, far = 70, aside = 45, from = 0.5, to = 1.1))(cards("tuft", 2, width = 0.9, height = 0.6, thin("blades", blades)))
      app.build("firs", strewn(160, near = 22, far = 90, aside = 60, from = 0.7, to = 1.3))(cards("fir", 3, width = 4.5, height = 9, thin("needles", needles)))
      app.build("trees", strewn(14, near = 12, far = 40, aside = 16, from = 0.8, to = 1.2))(StreetModels.tree(new Random(1)))
      val camera = new FlyingCamera(Pga3dPoint(0, 1.8, 0))
      camera.lookAt(Pga3dPoint(0, 2.6, 20))
      val eye = new AppEye(app)
      () => {
        eye.follow()
        BenchView(app.look(camera.pose))
      }
    })

  val all: ArraySeq[BenchScene] = ArraySeq(
    wood("cards-low-sun", "a meadow and a wood of upright cards against a low sun, which comes through them", isTowardsSun = true, isTimed = true),
    wood("cards-from-sun", "the same with the sun behind the eye", isTowardsSun = false, isTimed = false))
}
