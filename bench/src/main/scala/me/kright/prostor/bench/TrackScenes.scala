package me.kright.prostor.bench

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.examples.street.buildSquare
import me.kright.prostor.view.Displays
import me.kright.prostor.tracks.{GroundTracks, TrackKind}
import me.kright.prostor.importer.MeshShapes
import me.kright.prostor.model.*

import scala.collection.immutable.ArraySeq

/** What tyres leave on the ground. All of it is there before the first frame. */
object TrackScenes {
  private val up = Pga3dVector(0, 1, 0)

  /** @param at       the place by metres of the way
   *  @param strength by them too */
  private def slide(tracks: GroundTracks, metres: Double, width: Double = 0.21)(at: Double => Pga3dPoint)(strength: Double => Double): Unit = {
    val source = tracks.source()
    for (i <- 0 to (metres / 0.3).toInt) {
      source.touch(at(0.3 * i), up, width, strength(0.3 * i))
      tracks.advance(0)
    }
    source.close()
  }

  private def looking(app: ProstorApp, from: Pga3dPoint, at: Pga3dPoint, views: Displays) = {
    val camera = new FlyingCamera(from)
    camera.lookAt(at)
    app.look(camera.pose, views)
  }

  /** @param sunAside radians between the sun and the way of the eye */
  private def square(name: String, shows: String, sunHeight: Double, sunAside: Double) = new BenchScene(name, shows, 1280, 800, environment = _ => BenchSky(sunHeight, sunAside))((app, _) => {
    buildSquare(app)
    val (rubber, wet, dust) = (app.scope(new GroundTracks(app.scene, TrackKind.rubber)), app.scope(new GroundTracks(app.scene, TrackKind.wet)), app.scope(new GroundTracks(app.scene, TrackKind.dust)))
    for (x <- ArraySeq(-0.8, 0.8)) {
      // braking, let go for a moment
      slide(rubber, 40)(way => Pga3dPoint(x + 1.5, 0, -36 + way))(way => if (way > 22 && way < 24) 0 else Math.min(way / 8, 1))
      // a slide into a bend
      slide(rubber, 60, width = 0.24)(way => Pga3dPoint((12 + x) * Math.cos(way / 12) - 14, 0, (12 + x) * Math.sin(way / 12) - 22))(_ => 0.8)
      slide(wet, 45)(way => Pga3dPoint(x + 5, 0, -38 + way))(_ => 1)
      slide(dust, 45)(way => Pga3dPoint(x + 8.5 + 0.6 * Math.sin(way / 7), 0, -38 + way))(_ => 0.9)
    }
    // brakes that let go many times a second
    slide(rubber, 30)(way => Pga3dPoint(-1.8, 0, -36 + way))(way => if (way % 1.5 < 0.7) 0.7 else 0)
    val eye = new AppEye(app)
    val view = looking(app, from = Pga3dPoint(2.6, 1.6, -39), at = Pga3dPoint(2.6, 0, -29), Displays.single(fovY = 0.75, 1.6))
    () => {
      eye.follow()
      BenchView(view)
    }
  })

  private val hills = new BenchScene("tracks-hills", "tracks over hills and a kerb, near and up to 200 m away", 1280, 800, environment = _ => BenchSky(height = 0.35, aside = 1.2))((app, _) => {
    def height(x: Double, z: Double): Double = 0.9 * Math.sin(x / 17) * Math.cos(z / 23) + 0.02 * z

    app.build("hills")(Model(MeshShapes.terrain(cells = 256, minX = -256, minZ = -256, side = 512, height), Material("asphalt", baseColor = LinearColor(0.1, 0.1, 0.1), roughness = 0.85)))
    val rubber = app.scope(new GroundTracks(app.scene, TrackKind.rubber))
    app.build("kerb")(Model(SolidMesh.box("kerb", -6, -1, 11.6, 6, height(0, 11.6) + 0.09, 11.9), Material("kerb", baseColor = LinearColor(0.5, 0.08, 0.05), roughness = 0.6)))
    for (x <- ArraySeq(-0.8, 0.8)) {
      val source = rubber.source()
      for (i <- 0 to 1100) {
        val z = 3 + 0.2 * i
        val at = x + 6 * Math.sin(z / 30) - 1.5
        val isOnKerb = z > 11.6 && z < 11.9
        val slope = (x = (height(at + 0.1, z) - height(at - 0.1, z)) / 0.2, z = (height(at, z + 0.1) - height(at, z - 0.1)) / 0.2)
        source.touch(Pga3dPoint(at, if (isOnKerb) height(0, 11.6) + 0.09 else height(at, z), z), if (isOnKerb) up else Pga3dVector(-slope.x, 1, -slope.z), 0.21, 0.9)
      }
      rubber.advance(0)
    }
    val eye = new AppEye(app)
    val view = looking(app, from = Pga3dPoint(0, height(0, 0) + 1.2, 0), at = Pga3dPoint(0.3, height(0, 14) + 0.2, 16), Displays.single(fovY = 0.6, 1.6))
    () => {
      eye.follow()
      BenchView(view)
    }
  })

  private val worn = new BenchScene("tracks-worn", "four kilometres of tracks over one another where a car went round and round, on three displays", 7680, 1440, displays = 3, isTimed = true,
    environment = _ => BenchSky(height = 0.3, aside = 0.8))((app, _) => {
    buildSquare(app)
    val rubber = app.scope(new GroundTracks(app.scene, TrackKind.rubber, metres = 5000))
    val wheels = ArraySeq((5.2, 0.0), (6.8, 0.0), (6.3, 2.7), (7.9, 2.7)).map((radius, ahead) => (radius = radius, ahead = ahead, source = rubber.source()))
    for (i <- 0 to 3300) {
      for (wheel <- wheels) {
        val way = 0.3 * i
        val angle = (way + wheel.ahead) / 6.5
        val radius = wheel.radius + 0.8 * Math.sin(way * 0.013) + 0.3 * Math.sin(way * 0.11)
        wheel.source.touch(Pga3dPoint(radius * Math.cos(angle), 0, radius * Math.sin(angle)), up, 0.24, 0.55 + 0.35 * Math.sin(way * 0.07 + wheel.ahead))
      }
      rubber.advance(0)
    }
    val eye = new AppEye(app)
    val view = looking(app, from = Pga3dPoint(0, 1.2, -9.5), at = Pga3dPoint(0, 0.6, 0), Displays.fan(ArraySeq(-1.5, -0.5, 0.5, 1.5), fovY = 0.62))
    () => {
      eye.follow()
      rubber.advance(app.dt)
      BenchView(view)
    }
  })

  val all: ArraySeq[BenchScene] = ArraySeq(
    square("tracks", "black, wet and dusty tracks on a square: how they begin and end, bend and break", sunHeight = 0.6, sunAside = 1.2),
    square("tracks-low-sun", "the same against a low sun, where rubber and water shine", sunHeight = 0.14, sunAside = 0.12),
    hills, worn)
}
