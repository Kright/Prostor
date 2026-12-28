package me.kright.prostor.bench

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.pga3d.geom.Pga3dAABB
import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.examples.street.{CarModel, StreetModels}
import me.kright.prostor.light.{Beam, Lamp, LampColor}
import me.kright.prostor.model.*
import me.kright.prostor.sky.EarthSky
import me.kright.prostor.view.Exposure

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq
import scala.util.Random

/** glass that has a colour, on a car */
object GlassScenes {
  private val white = Material("bowl", baseColor = LinearColor(0.85, 0.85, 0.85), roughness = 0.4)
  private val bulb = Material("bulb", baseColor = LinearColor(0.8, 0.8, 0.8), roughness = 0.1)

  private def cover(name: String, color: LinearColor): Material = Material(name, transmission = 1, roughness = 0.05, doubleSided = true, baseColor = color)

  /** a white bowl with a bulb in it that is open along -z, and a cover before it; metres
   *
   * @param color of the cover */
  private def lamp(name: String, x: Double, color: LinearColor, glows: Boolean)(using Arena): Node = {
    val (wide, high, deep, wall) = (0.09, 0.07, 0.07, 0.006)
    def side(fromX: Double, fromY: Double, toX: Double, toY: Double): MeshPart = MeshPart(SolidMesh.box("bowl", fromX, fromY, -deep, toX, toY, 0), white)
    val glowing = if (glows) bulb.copy(emission = LinearColor(30_000, 24_000, 16_000)) else bulb
    Node(name, Placement.at(x, 0.74, -2.15), ArraySeq(
      MeshPart(SolidMesh.box("bowl", -wide, -high, -wall, wide, high, 0), white),
      side(-wide - wall, -high - wall, -wide, high + wall), side(wide, -high - wall, wide + wall, high + wall), side(-wide, -high - wall, wide, -high), side(-wide, high, wide, high + wall),
      MeshPart(SolidMesh.pane("cover", Pga3dPoint(-wide, -high, -deep), Pga3dPoint(-wide, high, -deep), Pga3dPoint(wide, high, -deep), Pga3dPoint(wide, -high, -deep)), cover(name, color))),
      children = ArraySeq(Node("bulb", Placement.at(0, 0, -0.035), ArraySeq(MeshPart(SolidMesh.sphere("bulb", 0.014), glowing)))))
  }

  private def car(tint: LinearColor, glows: Boolean)(using Arena): Model = {
    val plain = CarModel().withMaterials(material => if (material.name == "windows") material.copy(baseColor = tint) else material)
    val covers = ArraySeq("tail" -> LinearColor(0.75, 0.01, 0.01), "marker" -> LinearColor(0.95, 0.3, 0.005), "reverse" -> LinearColor(0.95, 0.95, 0.95))
    val lamps = for (side <- ArraySeq(-1, 1); ((name, color), i) <- covers.zipWithIndex) yield lamp(s"$name $side", side * (0.74 - 0.2 * i), color, glows)
    val shown = plain.root.children.filterNot(_.name.startsWith("brake"))
    Model(Node("car", plain.root.place, plain.root.parts, shown ++ lamps, plain.root.copies))
  }

  private def scene(name: String, what: String, isDark: Boolean, tint: LinearColor, pose: => Pga3dMotor, fovY: Double, isTimed: Boolean): BenchScene = {
    def sky: EarthSky = if (isDark) BenchSky(height = -0.5, aside = 0.4) else BenchSky(height = 0.6, aside = 2.4)
    new BenchScene(name, what, width = 1280, height = 800, hasRays = true, isTimed = isTimed, environment = _ => sky)((app, _) => {
      app.build("floor")(Model(SolidMesh.box("floor", Pga3dAABB(Pga3dPoint(-60, -1, -60), Pga3dPoint(60, 0, 60))), Material("floor", baseColor = LinearColor(0.2, 0.2, 0.2), roughness = 0.8)))
      app.build("house", FlatArray.from(ArraySeq(Placement.at(-9, 0, 14, yaw = Math.PI), Placement.at(9, 0, 20, yaw = Math.PI))))(StreetModels.house(windows = 5, floors = 3, LinearColor(0.7, 0.62, 0.5)))
      app.build("tree", FlatArray.from(ArraySeq.tabulate(5)(i => Placement.at(3.0 * i - 7, 0, 9.0 + i % 2, yaw = i, scale = 0.6))))(StreetModels.tree(new Random(1)))
      app.build("car")(car(tint, isDark))
      if (isDark) {
        val light = Lamp(Beam.around(_ => 6), LampColor.ofKelvin(2900), reach = 6)
        for (side <- ArraySeq(-1, 1); i <- 0 until 3) app.lights.add(light, Placement.at(side * (0.74 - 0.2 * i), 0.74, -2.185))
        app.lights.add(Lamp(Beam.cone(candela = 300, inner = 1.0, outer = 1.3), LampColor.ofKelvin(4000), reach = 40), Placement.at(3, 5, 6, yaw = Math.PI))
      }
      app.exposure = Exposure.ofEv100(if (isDark) 4 else 14)
      val view = app.look(pose, fovY)
      () => BenchView(view)
    })
  }

  private val green = LinearColor(0.35, 0.75, 0.5)
  private def behind: Pga3dMotor = Placement.looking(Pga3dPoint(1.7, 1.45, -4.6), Pga3dPoint(0.15, 0.9, -1.2)).pose

  val all: ArraySeq[BenchScene] = ArraySeq(
    scene("tinted-car", "red, amber and clear covers over white bowls, and green windows one behind another, by day", isDark = false, green, behind, fovY = 0.55, isTimed = true),
    scene("tinted-car-night", "white bulbs behind them", isDark = true, green, behind, fovY = 0.55, isTimed = false),
    scene("tinted-seat", "bronze windows from the seat", isDark = false, LinearColor(0.75, 0.5, 0.3), CarModel.seat(Pga3dMotor.id), fovY = 1.1, isTimed = true))
}
