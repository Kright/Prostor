package me.kright.prostor.examples

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.acoustics.{AcousticQuality, AcousticWorld, Ears}
import me.kright.prostor.engine.*
import me.kright.prostor.model.*
import me.kright.prostor.sound.{SoundDevice, SoundRecording, SoundWorld}
import org.lwjgl.glfw.GLFW.*

import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** For headphones: a small plane flies round who listens and over them, and H or any button of a gamepad takes the head away and gives it back.
 * `--wav file.wav` writes a round into a file, without a window and without a sound, and with `--speakers` as it is without the head. */
@main def headphones(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  val ears = if (own.contains("--speakers")) Ears.Speakers else Ears.Headphones
  Using.resource(new AcousticWorld(AcousticQuality.Usual, ears)) { acoustics =>
    val sound = new SoundWorld
    sound.space = acoustics
    own.filterNot(_ == "--speakers") match {
      case ArraySeq("--wav", file) => recordHeadphones(sound).writeWav(Path.of(file))
      case ArraySeq() => Using.resource(new ProstorApp("Headphones", 1280, 720, run)) { app =>
        if (run == null) app.scope(new SoundDevice(sound))
        playHeadphones(app, sound, acoustics)
      }
      case unknown => throw new IllegalArgumentException(s"${unknown.mkString(" ")} is unknown; there are --wav file.wav, --speakers and the options of a run without a window")
    }
  }
}

/** a round, with what is heard in words */
def recordHeadphones(sound: SoundWorld): SoundRecording = {
  val plane = sound.play(MadeSounds.plane(), Pga3dPoint(0, 0, 0) + PlaneRound.at(0), levelDb = 102, isLooped = true)
  SoundRecording.of(sound, frames = (PlaneRound.whole * 60).toInt, dt = 1.0 / 60) { (frame, dt) =>
    val from = PlaneRound.at(frame * dt)
    if (frame % 60 == 0) println(f"${frame / 60}%3d s  ${PlaneRound.words(from)}")
    plane.place = Pga3dPoint(0, 0, 0) + from
    sound.next(dt, Pga3dMotor.id)
  }
}

def playHeadphones(app: ProstorApp, sound: SoundWorld, acoustics: AcousticWorld): Unit = {
  val stone = Material("stone", baseColor = LinearColor(0.35, 0.33, 0.3), roughness = 0.8)
  val paint = Material("paint", baseColor = LinearColor(0.8, 0.1, 0.04), roughness = 0.4)
  app.build("floor")(Model(SolidMesh.box("floor", -20, -0.2, -20, 20, 0, 20), stone))
  val plane = app.build("plane")(Model(Node("plane", parts = ArraySeq(
    SolidMesh.box("body", -0.08, -0.08, -0.4, 0.08, 0.08, 0.4),
    SolidMesh.box("wings", -0.6, 0, 0, 0.6, 0.03, 0.25),
    SolidMesh.box("tail", -0.2, 0, -0.4, 0.2, 0.03, -0.28)).map(MeshPart(_, paint)))))
  val head = Placement.at(0, 1.7, 0)

  sound.settings = sound.settings.withVolume("master", 0.5)
  val motor = sound.play(MadeSounds.plane(), head.pose.origin + PlaneRound.at(0), levelDb = 102, isLooped = true)
  var time = 0.0
  var isPaused = false

  while (app.nextFrame()) {
    if (app.input.wasPressed(GLFW_KEY_SPACE)) isPaused = !isPaused
    if (app.input.wasPressed(GLFW_KEY_H) || app.input.controllers.exists(pad => (0 until pad.buttons.count).exists(pad.buttons.wasPressed))) {
      acoustics.ears = if (acoustics.ears == Ears.Headphones) Ears.Speakers else Ears.Headphones
    }
    turnVolume(app.input, sound)

    val dt = if (isPaused) 0 else app.dt
    time += dt
    val from = PlaneRound.at(time)
    motor.place = head.pose.origin + from
    app.scene.move(plane.root, Placement.looking(motor.place, head.pose.origin + PlaneRound.at(time + 0.01)))
    sound.next(dt, head.pose)

    val now = if (acoustics.ears == Ears.Headphones) "THE HEAD IS ON" else "the head is off: two speakers"
    app.text.line(s"$now    H, or any button of a gamepad", y = 0.03, size = 0.035)
    app.text.line(s"the plane is ${PlaneRound.words(from)}", y = 0.09, size = 0.035)
    app.text.line(f"for headphones, best with your eyes shut    up, down  the volume, ${sound.settings.volume("master")}%.1f    space  a pause", y = 0.94, size = 0.025)
    app.draw(app.look(head.pose))
  }
}
