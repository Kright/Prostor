package me.kright.prostor.examples.sounds

import me.kright.prostor.acoustics.{AcousticMesh, AcousticQuality, AcousticWorld, Ears, StandingMesh}
import me.kright.prostor.engine.ProstorApp
import me.kright.prostor.natives.UserFolders
import me.kright.prostor.sound.{SoundDevice, SoundWorld}

import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.nio.file.{Files, Path}

/** The sound of a demo and what its player has told of it: volumes, what is at their ears, and whether walls are heard. It is kept from run to run.
 *
 * @param file null for nowhere */
final class DemoSound(val world: SoundWorld, acoustics: AcousticWorld, file: Path | Null = null) {
  private var problem: String | Null = null
  /** null for a run that nobody hears */
  private var device: SoundDevice | Null = null
  private var kept = ""
  private var walls: AcousticMesh | Null = null
  private var standing: StandingMesh | Null = null
  private var isAmongWalls = true
  world.space = acoustics
  read()

  def ears: Ears = acoustics.ears

  def ears_=(told: Ears): Unit = acoustics.ears = told

  /** Once: what stands in the world of the demo. Without it the player is not asked about walls. */
  def surround(mesh: AcousticMesh): Unit = {
    walls = mesh
    hearsWalls = isAmongWalls
  }

  def hasWalls: Boolean = walls != null

  /** shadows and echoes of what stands there */
  def hearsWalls: Boolean = isAmongWalls

  def hearsWalls_=(told: Boolean): Unit = {
    isAmongWalls = told
    val (mesh, before) = (walls, standing)
    if (told && before == null && mesh != null) standing = acoustics.add(mesh)
    else if (!told && before != null) {
      before.close()
      standing = null
    }
  }

  /** what is wrong with the card or with the file, in words for a player; null if nothing is */
  def refusal: String | Null = {
    val ofCard = if (device == null) null else device.nn.refusal
    if (ofCard != null) ofCard else problem
  }

  /** Writes what has been told anew. Once a frame, but not while a slider is dragged. */
  def keep(): Unit = if (file != null && text != kept) {
    kept = text
    try {
      Files.createDirectories(file.toAbsolutePath.getParent)
      Files.writeString(file, kept)
      problem = null
    } catch { case e: IOException => problem = s"the settings of sound are not kept: $e" }
  }

  private def text: String = s"${DemoSound.lineOf(ears)}\n${if (isAmongWalls) "" else s"${DemoSound.noWalls}\n"}${world.settings.text}"

  private def read(): Unit = {
    if (file != null && Files.exists(file)) {
      try {
        val lines = Files.readString(file)
        world.settings = world.settings.changedBy(lines)
        Ears.values.find(told => lines.linesIterator.contains(DemoSound.lineOf(told))).foreach(ears = _)
        isAmongWalls = !lines.linesIterator.contains(DemoSound.noWalls)
      } catch {
        case e: (IllegalArgumentException | CharacterCodingException) => problem = s"$file is not understood, the usual settings are taken: ${e.getMessage}"
        case e: IOException => problem = s"the settings of sound are not read: $e"
      }
    }
    kept = text
  }
}


object DemoSound {
  private def lineOf(ears: Ears): String = s"ears = $ears"

  private val noWalls = "walls = false"

  /** With the sound card, closed with the app.
   *
   * @param name of the file beside the other settings of the demos
   * @param world with its buses */
  def open(app: ProstorApp, name: String, world: SoundWorld): DemoSound = {
    // Who is not asked yet has loudspeakers: plain stereo in headphones is what everybody knows, and a head heard by loudspeakers is wrong.
    val acoustics = app.scope(new AcousticWorld(if (app.device.physical.discrete) AcousticQuality.Usual else AcousticQuality.Light, Ears.Speakers))
    val made = new DemoSound(world, acoustics, new UserFolders("prostor").config.resolve(name))
    made.device = app.scope(new SoundDevice(world))
    made
  }
}
