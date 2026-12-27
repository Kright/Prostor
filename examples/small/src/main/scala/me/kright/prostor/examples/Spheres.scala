package me.kright.prostor.examples

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.*
import me.kright.prostor.engine.camera.FlyingCamera

import scala.util.Using

@main def spheres(options: String*): Unit = {
  Using.resource(new ProstorApp("Spheres", 1280, 720, HeadlessRun.of(options), inspector = true))(playSpheres)
}

def playSpheres(app: ProstorApp): Unit = {
  import app.given
  val pass = app.scope(new SpherePass(app.glsl, app.environment))
  val camera = new FlyingCamera(Pga3dPoint(0, 2, -8))
  val ball = new BouncingBall(startHeight = 3)
  val physics = new FixedStep(1.0 / 240)

  while (app.nextFrame()) {
    camera.fly(app.input, app.dt)
    physics.advance(app.dt)(ball.step(physics.step))
    val viewpoint = app.look(camera.pose, fovY = 1.0)
    app.draw(viewpoint) { list =>
      pass.draw(list, viewpoint, app.picture, ball.spheres(physics.share))
    }
  }
}
