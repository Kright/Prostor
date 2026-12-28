package me.kright.prostor.examples

import me.kright.gametools.pga3d.Pga3dMotor
import me.kright.prostor.acoustics.{AcousticQuality, AcousticWorld, Ears}
import me.kright.prostor.engine.*
import me.kright.prostor.model.*
import me.kright.prostor.sound.{SoundDevice, SoundRecording, SoundWorld}
import me.kright.prostor.view.LineColor
import org.lwjgl.glfw.GLFW.*

import java.lang.foreign.Arena
import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.util.Using

/** What walls do to sounds: a car drives by and something knocks, in a field, in a street, in a tunnel and behind a house, each with walls and without.
 * `sbt "walls tunnel"` begins with that one. `--wav folder` writes a file of each place there, without a window and without a sound, and with `--speakers` for who has no headphones. */
@main def walls(options: String*): Unit = {
  val (run, own) = HeadlessRun.split(options)
  val ears = if (own.contains("--speakers")) Ears.Speakers else Ears.Headphones
  given Arena = Arena.ofAuto().nn
  val places = PlaceToHear.all
  own.filterNot(_ == "--speakers") match {
    case ArraySeq("--wav", folder) => for (place <- places) {
      val file = Path.of(folder, s"${place.name}.wav").nn
      recordWalls(place, ears).writeWav(file)
      println(f"$file: ${PlaceSounds.pass}%.0f s with walls, as many without, and both again")
    }
    case names if names.isEmpty || (names.size == 1 && places.exists(_.name == names(0))) => Using.resource(new ProstorApp("Walls", 1280, 720, run)) { app =>
      val sound = new SoundWorld
      if (run == null) app.scope(new SoundDevice(sound))
      playWalls(app, sound, app.scope(new AcousticWorld(AcousticQuality.Usual, ears)), first = Math.max(0, places.indexWhere(place => names.contains(place.name))))
    }
    case unknown => throw new IllegalArgumentException(s"${unknown.mkString(" ")} is unknown; there are ${places.map(_.name).mkString(", ")}, --wav folder, --speakers and the options of a run without a window")
  }
}

private val standing: Pga3dMotor = Placement.at(0, 1.7, 0).pose

/** the car goes by with walls, comes back without, and both again */
def recordWalls(place: PlaceToHear, ears: Ears): SoundRecording = Using.resource(new AcousticWorld(AcousticQuality.Usual, ears)) { acoustics =>
  val sound = new SoundWorld
  sound.space = acoustics
  val heard = new PlaceSounds(place, sound, acoustics)
  SoundRecording.of(sound, frames = (4 * PlaceSounds.pass * 60).toInt, dt = 1.0 / 60) { (frame, dt) =>
    heard.isWalled = (frame * dt / PlaceSounds.pass).toInt % 2 == 0
    heard.drive(frame * dt)
    sound.next(dt, standing)
  }
}

def playWalls(app: ProstorApp, sound: SoundWorld, acoustics: AcousticWorld, first: Int = 0): Unit = {
  sound.space = acoustics
  sound.settings = sound.settings.withVolume("master", 0.5)
  given Arena = Arena.ofAuto().nn
  val places = PlaceToHear.all
  val red = Material("paint", baseColor = LinearColor(0.8, 0.1, 0.04), roughness = 0.4)
  val white = Material("cover", baseColor = LinearColor(0.7, 0.7, 0.65), roughness = 0.7)
  val car = app.build("car")(Model(SolidMesh.box("car", PlaceSounds.carBox), red))
  val lorry = app.build("lorry")(Model(SolidMesh.box("lorry", PlaceSounds.lorryBox), white))

  var number = first
  var heard = new PlaceSounds(places(number), sound, acoustics)
  var seen = app.build("place")(places(number).model)
  var time = 0.0
  var isPaused, hasLines = false

  while (app.nextFrame()) {
    val pads = app.input.controllers
    val isNext = app.input.wasPressed(GLFW_KEY_P) || pads.exists(_.buttons.wasPressed(0))
    if (isNext) {
      number = (number + 1) % places.size
      val isWalled = heard.isWalled
      heard.close()
      seen.close()
      heard = new PlaceSounds(places(number), sound, acoustics)
      heard.isWalled = isWalled
      seen = app.build("place")(places(number).model)
      time = 0
    }
    if (app.input.wasPressed(GLFW_KEY_W) || pads.exists(pad => (1 until pad.buttons.count).exists(pad.buttons.wasPressed))) heard.isWalled = !heard.isWalled
    if (app.input.wasPressed(GLFW_KEY_H)) acoustics.ears = if (acoustics.ears == Ears.Headphones) Ears.Speakers else Ears.Headphones
    if (app.input.wasPressed(GLFW_KEY_L)) hasLines = !hasLines
    if (app.input.wasPressed(GLFW_KEY_SPACE)) isPaused = !isPaused
    turnVolume(app.input, sound)

    val dt = if (isPaused) 0 else app.dt
    time += dt
    heard.drive(time)
    app.scene.move(car.root, heard.carPlace)
    // out of sight where there is none
    app.scene.move(lorry.root, if (heard.place.hasLorry) heard.lorryPlace else Placement.at(0, -100, 0))
    sound.next(dt, standing, isCut = isNext)

    if (hasLines) for (edge <- acoustics.lines.iterator) app.lines.add(edge.a, edge.b, LineColor.yellow)
    app.text.line(s"${heard.place.name.toUpperCase}, ${if (heard.isWalled) "WITH WALLS" else "without walls"}", y = 0.03, size = 0.04)
    app.text.line(heard.place.words, y = 0.09, size = 0.025)
    app.text.line(s"P, or the first button of a gamepad  the next place    W, or any other button  the walls, there or not", y = 0.13, size = 0.025)
    app.text.line(s"the car  ${sound.explain(heard.car)}", y = 0.86, size = 0.02)
    app.text.line(s"the knocks  ${sound.explain(heard.knocks)}", y = 0.89, size = 0.02)
    val ears = if (acoustics.ears == Ears.Headphones) "headphones" else "speakers"
    app.text.line(f"H  made for $ears    L  the walls as they are heard    up, down  the volume, ${sound.settings.volume("master")}%.1f    space  a pause", y = 0.94, size = 0.025)
    app.draw(app.look(standing))
  }
}
