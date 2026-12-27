package me.kright.prostor.examples

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera
import me.kright.prostor.model.*

import scala.util.Using

@main def hello(options: String*): Unit = {
  Using.resource(new ProstorApp("Hello", 1280, 720, HeadlessRun.of(options)))(playHello)
}

def playHello(app: ProstorApp): Unit = {
  val stone = Material("stone", baseColor = LinearColor(0.35, 0.33, 0.3), roughness = 0.8)
  val paint = Material("paint", baseColor = LinearColor(0.8, 0.2, 0.04), roughness = 0.4)
  app.build("floor")(Model(SolidMesh.box("floor", -10, -0.2, -10, 10, 0, 10), stone))
  val box = app.build("box")(Model(SolidMesh.box("box", -0.5, -0.5, -0.5, 0.5, 0.5, 0.5), paint))
  val camera = new FlyingCamera(Pga3dPoint(0, 2, -5))
  camera.lookAt(Pga3dPoint(0, 0.8, 0))
  val eye = new AppEye(app)

  while (app.nextFrame()) {
    eye.follow()
    camera.fly(app.input, app.dt)
    app.scene.move(box.root, Placement.at(0, 1 + 0.2 * Math.sin(2 * app.time), 0, yaw = 0.6 + app.time))
    app.draw(app.look(camera.pose))
  }
}
