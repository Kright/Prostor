package me.kright.prostor.examples

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.engine.*
import me.kright.prostor.model.*
import me.kright.prostor.sound.{LowPass, SoundDevice, SoundEffect, SoundStream, SoundWorld}
import org.lwjgl.glfw.GLFW.*

import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** A siren drives by, there and back at 90 km/h, with music from a file: the one that is named, WAV or OGG, or one made here. */
@main def siren(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  Using.resource(new ProstorApp("Siren", 1280, 720, run)) { app =>
    val sound = new SoundWorld
    if (run == null) app.scope(new SoundDevice(sound))
    val file = if (own.nonEmpty) Path.of(own(0)) else MadeSounds.writeMusic()
    playSiren(app, sound, SoundStream.open(file))
  }
}

def playSiren(app: ProstorApp, sound: SoundWorld, music: SoundStream): Unit = {
  val asphalt = Material("asphalt", baseColor = LinearColor(0.05, 0.05, 0.05), roughness = 0.9)
  val paint = Material("paint", baseColor = LinearColor(0.8, 0.1, 0.04), roughness = 0.4)
  app.build("road")(Model(SolidMesh.box("road", -200, -0.2, 4, 200, 0, 12), asphalt))
  val car = app.build("car")(Model(SolidMesh.box("car", -2.2, 0.3, -0.9, 2.2, 1.6, 0.9), paint))
  val aside = Placement.at(0, 1.7, 0)
  val speed = 25.0
  val end = 120.0
  val roof = 2.2

  sound.settings = sound.settings.withVolume("master", 0.5)
  val siren = sound.play(MadeSounds.siren(), Pga3dPoint(end, roof, 8), levelDb = 110, isLooped = true)
  val track = sound.playFlat(music, gain = 0.2, isLooped = true)
  val closedCar: ArraySeq[SoundEffect] = ArraySeq(new LowPass(900))
  var way = 0.0
  var isPaused = false
  var isInside = false

  while (app.nextFrame()) {
    if (app.input.wasPressed(GLFW_KEY_SPACE)) isPaused = !isPaused
    if (app.input.wasPressed(GLFW_KEY_M)) track.gain = if (track.gain > 0) 0 else 0.2
    val isCut = app.input.wasPressed(GLFW_KEY_C)
    if (isCut) {
      isInside = !isInside
      sound.outside.effects = if (isInside) closedCar else ArraySeq.empty
      sound.outside.gain = if (isInside) 0.25 else 1
    }
    turnVolume(app.input, sound)

    val dt = if (isPaused) 0 else app.dt
    way = (way + speed * dt) % (4 * end)
    val x = Math.abs(way - 2 * end) - end
    app.scene.move(car.root, Placement.at(x, 0, 8))
    siren.place = Pga3dPoint(x, roof, 8)
    val head = if (isInside) Placement.at(x, 1.2, 8, yaw = if (way < 2 * end) Math.PI / 2 else -Math.PI / 2) else aside
    sound.next(dt, head.pose, isCut)

    app.text.line(f"up, down  the volume, ${sound.settings.volume("master")}%.1f    M  music    C  from inside the car    space  a pause", y = 0.03, size = 0.025)
    app.text.line(s"siren  ${sound.explain(siren)}", y = 0.08, size = 0.025)
    app.draw(app.look(head.pose))
  }
}
