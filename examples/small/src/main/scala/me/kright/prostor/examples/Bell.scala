package me.kright.prostor.examples

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.*
import me.kright.prostor.model.*
import me.kright.prostor.sound.{SoundDevice, SoundWorld}
import org.lwjgl.glfw.GLFW.*

import scala.util.Using

/** A bell that goes round who listens: a turn in 12 seconds, and nearer and farther meanwhile. */
@main def bell(options: String*): Unit = {
  val run = HeadlessRun.of(options)
  Using.resource(new ProstorApp("Bell", 1280, 720, run)) { app =>
    val sound = new SoundWorld
    if (run == null) app.scope(new SoundDevice(sound))
    playBell(app, sound)
  }
}

/** by the arrows up and down */
def turnVolume(input: FrameInput, sound: SoundWorld): Unit = {
  val change = if (input.wasPressed(GLFW_KEY_UP)) 0.1 else if (input.wasPressed(GLFW_KEY_DOWN)) -0.1 else 0
  if (change != 0) sound.settings = sound.settings.withVolume("master", Math.max(0.0, Math.min(1.0, sound.settings.volume("master") + change)))
}

def playBell(app: ProstorApp, sound: SoundWorld): Unit = {
  val stone = Material("stone", baseColor = LinearColor(0.35, 0.33, 0.3), roughness = 0.8)
  val bronze = Material("bronze", baseColor = LinearColor(0.7, 0.4, 0.15), roughness = 0.3, metallic = 1)
  app.build("floor")(Model(SolidMesh.box("floor", -20, -0.2, -20, 20, 0, 20), stone))
  val ball = app.build("bell")(Model(SolidMesh.sphere("bell", radius = 0.25), bronze))
  val head = Placement.at(0, 1.7, 0)

  sound.settings = sound.settings.withVolume("master", 0.5)
  val ringing = sound.play(MadeSounds.bell(), Pga3dPoint(0, 1.7, 4), levelDb = 95, isLooped = true)
  var turn = 0.0
  var isPaused = false

  while (app.nextFrame()) {
    if (app.input.wasPressed(GLFW_KEY_SPACE)) isPaused = !isPaused
    turnVolume(app.input, sound)

    val dt = if (isPaused) 0 else app.dt
    turn += 2 * Math.PI / 12 * dt
    val far = 4 + 2.5 * Math.sin(0.7 * turn)
    ringing.place = Pga3dPoint(-far * Math.sin(turn), 1.7, far * Math.cos(turn))
    app.scene.move(ball.root, Placement.at(ringing.place.x, ringing.place.y, ringing.place.z))
    sound.next(dt, head.pose)

    app.text.line(f"up, down  the volume, ${sound.settings.volume("master")}%.1f    space  a pause", y = 0.03, size = 0.025)
    app.text.line(f"${Math.toDegrees(turn) % 360}%.0f° to the right.  ${sound.explain(ringing)}", y = 0.08, size = 0.025)
    app.draw(app.look(head.pose))
  }
}
