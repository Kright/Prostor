package me.kright.prostor.bench

import me.kright.gametools.flatarray.FlatArray
import me.kright.prostor.engine.{AppEye, ProstorApp}
import me.kright.prostor.light.{Beam, Lamp, LampColor}
import me.kright.prostor.model.*
import me.kright.prostor.nature.{Bridge, Ground, Land, Lands, Road, RoadOutline, Roads, RoadTilt, Yard, Yards}
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.view.Exposure
import me.kright.prostor.sky.{Clouds, EarthSky, SkyClock}
import me.kright.gametools.pga3d.Pga3dPoint

import java.lang.foreign.Arena
import scala.collection.immutable.ArraySeq

/** the ground of `prostor-nature`, with nothing on it */
object GroundScenes {
  private val hills = Land(Lands.level(Lands.hills(high = 60, seed = 3), x = 0, z = 0, radius = 60, height = 30))
  private val bareHills = Land(Lands.hills(high = 30, seed = 3), cover = (_, _) => 0)
  private val valley = Land(Lands.island(half = 2500, high = 480, seed = 7), water = 0)
    .withRoads(Road.asphalt(Array(Pga3dPoint(230, 0, 268), Pga3dPoint(0, 0, 262), Pga3dPoint(-250, 0, 600), Pga3dPoint(-745, 0, 160), Pga3dPoint(60, 0, -430), Pga3dPoint(730, 0, 20)), isClosed = true), Road.dirt(Array(Pga3dPoint(205, 0, 230), Pga3dPoint(150, 0, 330), Pga3dPoint(30, 0, 420))))

  private val rolling = Land((x, z) => 30 + 7 * Math.sin(z / 32) * Math.cos(x / 70), cover = (_, _) => 0)
    .withRoads(Road.asphalt(Array(Pga3dPoint(10, 36, -120), Pga3dPoint(0, 44, -20), Pga3dPoint(-20, 34, 80), Pga3dPoint(20, 34, 200), Pga3dPoint(110, 40, 300)), autoHeight = false))

  private val leaning = Land(Lands.hills(high = 40, seed = 5), cover = (_, _) => 0)
    .withRoads(Road.asphalt(Array(Pga3dPoint(-300, 0, 0), Pga3dPoint(-200, 0, 0), Pga3dPoint(-60, 0, 0), Pga3dPoint(40, 0, 60), Pga3dPoint(60, 0, 200)), width = 40, tilt = RoadTilt.forSpeed(45, most = 0.2)))

  private val gorge = Land((x, z) => 40 + 4 * Math.sin(z / 40) - 26 * Math.exp(-(x + 0.2 * z) * (x + 0.2 * z) / 700), cover = (_, _) => 0)
    .withRoads(Road.asphalt(Array(Pga3dPoint(-160, 0, -40), Pga3dPoint(-60, 0, -10), Pga3dPoint(40, 0, 0), Pga3dPoint(110, 0, 50), Pga3dPoint(130, 0, 160)), tilt = RoadTilt.forSpeed(25, most = 0.12),
      bridges = ArraySeq(Bridge(Pga3dPoint(-46, 0, -8), Pga3dPoint(50, 0, 4)))))

  /** @param up metres over the ground */
  private def scene(name: String, shows: String, land: Land, x: Double, z: Double, up: Double, toX: Double, toZ: Double, toUp: Double, types: ArraySeq[MaterialType[?]] = Ground.types ++ Roads.types)
                   (things: (ProstorApp, Ground) => Unit = (_, _) => ()): BenchScene =
    new BenchScene(name, shows, 1280, 720, types = types, isTimed = true,
      environment = _ => new EarthSky(new SkyClock(latitude = 0.8, dayOfYear = 232, solarHour = 10), clouds = Clouds(cover = 0.25)))((app, _) => {
      val eye = new AppEye(app)
      val ground = new Ground(app, land)
      things(app, ground)
      val stand = Placement.looking(Pga3dPoint(x, land.height(x, z) + up, z), Pga3dPoint(toX, land.height(toX, toZ) + toUp, toZ)).pose
      () => {
        eye.follow()
        val view = app.look(stand)
        ground.follow(view)
        BenchView(view)
      }
    })

  /** two lamps 0.6 m over turf that shine along it, on hills with hollows of their own */
  private def headlamps: BenchScene = new BenchScene("ground-headlamps", "turf in the light of headlamps that shine along it, and the feet of what throws shadows there", 1280, 720, types = Ground.types, isTimed = true,
    environment = _ => BenchSky(height = -0.5, aside = 0.5))((app, _) => {
    val ground = new Ground(app, bareHills)
    def on(x: Double, z: Double, up: Double = 0): Placement = Placement.at(x, bareHills.height(x, z) + up, z)
    val grey = Material("grey", baseColor = LinearColor(0.1, 0.1, 0.1), roughness = 0.9)
    app.build("post", FlatArray.from(ArraySeq(on(0.4, 7), on(-1, 12), on(1.5, 20))))(Model(SolidMesh.box("post", -0.04, -0.1, -0.04, 0.04, 1.1, 0.04), grey))
    app.build("wheel", FlatArray.from(ArraySeq(on(1.4, 8, up = 0.31), on(-0.8, 9.5, up = 0.31))))(Model(SolidMesh.cylinder("wheel", radius = 0.32, length = 0.22), grey))
    for (x <- Seq(-0.6, 0.6)) app.lights.add(Lamp(Beam.cone(candela = 20_000, inner = 0.05, outer = 0.5), LampColor.ofKelvin(4300), reach = 60), Placement.at(x, bareHills.height(x, 2) + 0.6, 2, pitch = -0.035))
    app.exposure = Exposure.ofEv100(6)
    val stand = Placement.looking(Pga3dPoint(1.8, bareHills.height(1.8, 3.5) + 1.3, 3.5), Pga3dPoint(0, bareHills.height(0, 9), 9)).pose
    () => {
      val view = app.look(stand)
      ground.follow(view)
      BenchView(view)
    }
  })

  val all: ArraySeq[BenchScene] = ArraySeq(
    headlamps,
    scene("ground-hills", "grass, litter and hills to the horizon from a man's height, by the windows and patches of the ground", hills, x = 0, z = -40, up = 1.8, toX = 0, toZ = 60, toUp = 0)(),
    scene("ground-road", "where a dirt road crosses asphalt with lines, mountains of rock and snow behind", valley, x = 158, z = 246, up = 4, toX = 200, toZ = 290, toUp = 1)(),
    scene("ground-from-above", "an island from 300 m: every kind of ground far away, its cells coarse from the start", valley, x = 700, z = 600, up = 300, toX = -300, toZ = -300, toUp = 0)(),
    scene("ground-crest", "a road with heights of its own: up to a crest over a dam, down through a hill", rolling, x = 40, z = -75, up = 22, toX = -5, toZ = 10, toUp = 0)(),
    scene("ground-tilted", "a bend of 40 m of asphalt that begins to lean into it", leaning, x = -90, z = 0, up = 6, toX = 0, toZ = 30, toUp = 0)(),
    scene("road-things", "a leaning bend with a kerb inside, a rail and lanterns outside", leaning, x = -45, z = -12, up = 2.2, toX = 28, toZ = 32, toUp = 0)(alongRoad),
    scene("road-bridge", "a bridge in a leaning bend over a gorge, from the seat of who comes to it", gorge, x = -62, z = -9, up = 1.4, toX = 10, toZ = 0, toUp = 25)(new Roads(_, _)),
    scene("road-bridge-below", "the same from the bottom of the gorge: its box, its piers and the ground in its shade", gorge, x = 4, z = -34, up = 1.7, toX = 2, toZ = 4, toUp = 16)(new Roads(_, _)),
    scene("ground-plots", "two plots with streets of a program: how the ground of the land ends before theirs, near and far, and a road that runs in", Yards.land, x = -8, z = -32, up = 3, toX = 14, toZ = 40, toUp = 0, types = Ground.types :+ Yard.yard) { (app, ground) =>
      for (yard <- Yards.all) Yard.paint(app, ground, Yard.show(app, yard))
    },
  )

  private def alongRoad(app: ProstorApp, ground: Ground): Unit = {
    val line = leaning.roadLines(0)
    val steel = Material("steel", baseColor = LinearColor(0.5, 0.5, 0.5), roughness = 0.45, metallic = 1)
    val stripes = RawImage("stripes", 4, 4)((_, y) => if (y < 2) 0xffb0_2020 else 0xffd0_d0d0)(using Arena.global)
    val painted = Material("kerb", roughness = 0.7, baseColorMap = new Texture(stripes, Wrap.Repeat, Wrap.Repeat, smooth = false))
    val (from, to) = (line.metresTo(line.nearest(-60, 0)), line.metresTo(line.nearest(60, 200)))
    app.build("rail")(line.swept("rail", steel, from, to, aside = 21.5)(RoadOutline.rail*))
    app.build("post", line.places(every = 4, aside = 21.5, from, to))(Model(SolidMesh.box("post", -0.05, -0.3, -0.05, 0.05, 0.7, 0.05), steel))
    app.build("kerb")(line.swept("kerb", painted, from, to, aside = -20.3)(RoadOutline.kerb*))
    app.build("lantern", line.places(every = 25, aside = 23, from, to))(Model(SolidMesh.cone("lantern", radius = 0.12, toRadius = 0.06, y = -0.3, toY = 8), steel))
  }
}
