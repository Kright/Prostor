package me.kright.prostor.engine

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dVector}
import me.kright.prostor.light.{Beam, Lamp, LampColor}
import me.kright.prostor.model.*
import me.kright.prostor.view.{DirectionalLight, Environment, HdrTestPixels, Illuminance, PlainEnvironment, Radiance}
import me.kright.prostor.vulkan.VulkanPhysicalDevice

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** Upright cards of grass as games have them, with normals that look up: two in one place, one for each side, or one of two sides. */
class ThinCardsSuite extends ProstorAppTests {
  private val up = Pga3dVector(0, 1, 0)
  private val black = Radiance(0, 0, 0)
  private val corners = ArraySeq(Pga3dPoint(-1, -1, 0), Pga3dPoint(1, -1, 0), Pga3dPoint(1, 1, 0), Pga3dPoint(-1, 1, 0))

  private def grass(share: Double): Material =
    Material("grass", baseColor = LinearColor(0.3, 0.5, 0.1), roughness = 1, specular = 0, diffuseTransmission = share)

  private def card(corners: ArraySeq[Pga3dPoint], normal: Pga3dVector)(using Arena): Mesh =
    Mesh("card", FlatArray.from(corners), triangles = Array(0, 1, 2, 0, 2, 3), normals = FlatArray.from(ArraySeq.fill(4)(normal)))

  private def twins(material: Material, normal: Pga3dVector = up)(using Arena): Model =
    Model(Node("tuft", parts = ArraySeq(MeshPart(card(corners, normal), material), MeshPart(card(corners.reverse, normal), material))))

  private def single(material: Material, normal: Pga3dVector = up)(using Arena): Model = Model(card(corners, normal), material.copy(doubleSided = true))

  private def sunny(isSunBehind: Boolean, sky: Radiance = black): PlainEnvironment =
    new PlainEnvironment(sky, black, DirectionalLight(Pga3dVector(0.1, 0.5, if (isSunBehind) 1 else -1).normalizedByNorm, Illuminance(50_000, 50_000, 50_000)))

  private def seen(device: VulkanPhysicalDevice, environment: Environment, yaw: Double = 0, more: ProstorApp => Unit = _ => ())(model: Arena ?=> Model): ArraySeq[Double] = {
    Using.resource(headlessApp(device, frames = 5, width = 100, height = 100, environment = environment)) { app =>
      app.scene.move(app.build("tuft")(model).root, Placement.at(0, 0, 1.5, yaw = yaw).pose)
      more(app)
      emptyTurn(app)
      app.nextFrame()
      app.draw(app.look(Pga3dMotor.id))
      val pixels = HdrTestPixels.of(app.picture)(using app.device)
      ArraySeq.from(for (y <- 25 until 75; x <- 25 until 75) yield pixels.nits(x, y).g)
    }
  }

  private def requireAlike(a: ArraySeq[Double], b: ArraySeq[Double], what: String): Unit =
    assert(a.min > 1 && a.lazyZip(b).forall((x, y) => Math.abs(x / y - 1) < 0.002), s"$what: ${a.min} to ${a.max}, ${b.min} to ${b.max}")

  cardTest("grass is alike from both sides, the sun before it or behind, without spots: two cards or one of two sides") { device =>
    for ((name, plant) <- ArraySeq[(String, Arena ?=> Model)](("twins", twins(grass(0.2))), ("twins of two sides", twins(grass(0.2).copy(doubleSided = true))), ("one card", single(grass(0.2))))) {
      val ways = for (isSunBehind <- ArraySeq(false, true); yaw <- ArraySeq(0.0, Math.PI)) yield seen(device, sunny(isSunBehind), yaw)(plant)
      assert(ways(0).min > 0.998 * ways(0).max, name)
      for (way <- ways) requireAlike(way, ways(0), name)
    }
  }

  cardTest("two cards and one of two sides are one picture, whatever their normals are") { device =>
    for (normal <- ArraySeq(up, Pga3dVector(0.3, 0.8, 0.5).normalizedByNorm, Pga3dVector(0.2, 0.6, -0.7).normalizedByNorm); isSunBehind <- ArraySeq(false, true)) {
      val material = grass(0.3).copy(specular = 1, roughness = 0.5)
      val environment = sunny(isSunBehind, sky = Radiance(3000, 3000, 3000))
      requireAlike(seen(device, environment)(twins(material, normal)), seen(device, environment)(single(material, normal)), s"$normal, $isSunBehind")
    }
  }

  cardTest("a leaf with its own normal lets its share through: the side away from the sun has it, the other the rest") { device =>
    def leaf(isSunBehind: Boolean): Double = seen(device, sunny(isSunBehind))(single(grass(0.2), Pga3dVector(0, 0, -1))).max

    assert(Math.abs(leaf(isSunBehind = true) / leaf(isSunBehind = false) - 0.2 / 0.8) < 0.01)
  }

  cardTest("without a share a triangle that looks away from the sun is black, and a back turns its normal round") { device =>
    assert(seen(device, sunny(isSunBehind = true))(twins(grass(0))).max == 0 && seen(device, sunny(isSunBehind = false))(twins(grass(0))).min > 100)
    val ofBothSides = for (yaw <- ArraySeq(0.0, Math.PI)) yield seen(device, sunny(isSunBehind = false), yaw)(single(grass(0))).max
    assert(ofBothSides.count(_ == 0) == 1, ofBothSides.toString)
  }

  cardTest("what shades a tuft shades both of its cards") { device =>
    def roof(app: ProstorApp): Unit = app.build("roof")(Model(SolidMesh.box("roof", -20, 4, -20, 20, 4.1, 20), Material("roof")))

    for (isSunBehind <- ArraySeq(false, true)) assert(seen(device, sunny(isSunBehind), more = roof)(twins(grass(0.4))).max == 0)
  }

  cardTest("a lamp lights both cards of a tuft, from before and from behind") { device =>
    def byLamp(share: Double, z: Double): ArraySeq[Double] = {
      val none = new PlainEnvironment(black, black, DirectionalLight(up, Illuminance(0, 0, 0)))
      seen(device, none, more = _.lights.add(Lamp(Beam.point(10_000), LampColor.white, reach = 30), Placement.at(0, 3, 1.5 + z)))(twins(grass(share)))
    }

    val (before, behind) = (byLamp(0.4, z = -3), byLamp(0.4, z = 3))
    assert(before.min > 1 && before.lazyZip(behind).forall((a, b) => Math.abs(a / b - 1) < 0.01), s"${before.min} ${before.max} ${behind.min} ${behind.max}")
    assert(byLamp(share = 0, z = 3).max == 0)
  }
}
