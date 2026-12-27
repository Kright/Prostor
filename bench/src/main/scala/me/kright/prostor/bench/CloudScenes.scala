package me.kright.prostor.bench

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dVector}
import me.kright.prostor.engine.AppEye
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.view.Displays
import me.kright.prostor.model.*
import me.kright.prostor.sky.Clouds

import scala.collection.immutable.ArraySeq

/** among clouds and over them, over a level ground */
object CloudScenes {
  /** m */
  private val distances = ArraySeq(15, 640, 80, 1500, 40, 320, 160)

  /** on three displays: balloons side by side, as large to the eye and at other distances each */
  private def aloft(name: String, shows: String, eye: Pga3dPoint, sun: Double, look: Pga3dVector): BenchScene = {
    new BenchScene(name, shows, width = 7680, height = 1440, displays = 3, isTimed = true,
      environment = _ => BenchSky(height = sun, aside = 0.9, clouds = Clouds(cover = 0.6)))((app, _) => {
      app.build("ground")(Model(SolidMesh.box("ground", -30000, -10, -30000, 30000, 0, 30000), Material("ground", baseColor = LinearColor(0.12, 0.15, 0.06), roughness = 0.9)))
      for (i <- 0 until 14) {
        val metres = distances(i % distances.size)
        val aside = 0.12 * (i - 6.5)
        val balloon = app.build("balloon")(Model(SolidMesh.sphere("balloon", 1), Material("cloth", baseColor = LinearColor(0.7, 0.08, 0.04), roughness = 0.6)))
        app.scene.move(balloon.root, Placement.at(eye.x + Math.sin(aside) * metres, eye.y - 0.02 * metres, eye.z + Math.cos(aside) * metres, yaw = 0, scale = 0.035 * metres))
      }
      val camera = new FlyingCamera(eye)
      camera.lookAt(eye + look)
      val meter = new AppEye(app)
      () => {
        meter.follow()
        BenchView(app.look(camera.pose, Displays.row(count = 3, width = 0.6, height = 0.34, distance = 0.6, turn = 0.9, gap = 0)))
      }
    })
  }

  /** balls of lacquer over balls of silver, rougher from the left to the right */
  private def balls(name: String, shows: String, eye: Pga3dPoint, sun: Double): BenchScene = {
    new BenchScene(name, shows, width = 1920, height = 1080, isTimed = true, environment = _ => BenchSky(height = sun, aside = 2.2, clouds = Clouds(cover = 0.45)))((app, _) => {
      app.build("ground")(Model(SolidMesh.box("ground", -30000, -10, -30000, 30000, 0, 30000), Material("ground", baseColor = LinearColor(0.12, 0.15, 0.06), roughness = 0.9)))
      val lacquer = Material("lacquer", baseColor = LinearColor(0.5, 0.035, 0.02))
      val silver = Material("silver", baseColor = LinearColor(0.7, 0.7, 0.72), metallic = 1)
      for ((roughness, i) <- ArraySeq(0.05, 0.1, 0.15, 0.2, 0.28).zipWithIndex; (material, y) <- ArraySeq(lacquer -> 1.1, silver -> -1.1)) {
        val ball = app.build("ball")(Model(SolidMesh.sphere("ball", 1), material.copy(roughness = roughness)))
        app.scene.move(ball.root, Placement.at(eye.x + 4.4 - 2.2 * i, eye.y + y, eye.z + 6, yaw = 0))
      }
      val camera = new FlyingCamera(eye)
      camera.lookAt(eye + Pga3dVector(0, 0, 1))
      val meter = new AppEye(app)
      () => {
        meter.follow()
        BenchView(app.look(camera.pose, Displays.row(count = 1, width = 1.0, height = 0.5625, distance = 0.7, turn = 0, gap = 0)))
      }
    })
  }

  val all: ArraySeq[BenchScene] = ArraySeq(
    aloft("clouds-inside", "at the rim of a cloud: what is farther sinks in it, near and far clouds go over into each other", eye = Pga3dPoint(3900, 1650, 600), sun = 0.6, look = Pga3dVector(0, 0, 1)),
    aloft("clouds-above", "the clouds from above by a low sun: their shadows on each other and on the ground", eye = Pga3dPoint(0, 2400, 0), sun = 0.15, look = Pga3dVector(0, -0.2, 1)),
    balls("clouds-mirrored", "clouds under the horizon in smooth balls: sharp on the left, softer to the right, no line at the horizon", eye = Pga3dPoint(0, 2600, 0), sun = 0.4))
}
