package me.kright.prostor.voices

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.sound.{Directivity, SoundBus, SoundWorld}

import scala.collection.immutable.ArraySeq

/** All of an ordinary car that is heard: its engine at the bonnet, at the exhaust and through the floor, its gears and its tyres. Who has another engine of their own makes the tyres alone, as here.
 *
 * @param bonnet  in the axes of the car: x to its left, y up, z ahead; `exhaust` too
 * @param pipeSides how much softer the exhaust is ahead of the car than behind it
 * @param gearbox where its gears are heard
 * @param floor   where the body is heard that the engine shakes: under the seats
 * @param wheels  where they touch the ground
 * @param seed    another one for each car
 * @param ofEngine the bus, `outside` of the world if null; `ofTyres` too, and `ofBody`, which is heard inside of the car */
final class CarSources(world: SoundWorld, engineSound: EngineSound = EngineSound.four, tyreSound: TyreSound = TyreSound(), gearSound: GearSound = GearSound.road,
                       bonnet: Pga3dPoint = Pga3dPoint(0, 0.6, 1.3), exhaust: Pga3dPoint = Pga3dPoint(-0.45, 0.3, -2), pipeSides: Directivity = Directivity.pipe,
                       gearbox: Pga3dPoint = Pga3dPoint(0, 0.35, 0.3), floor: Pga3dPoint = CarSources.floor,
                       wheels: ArraySeq[Pga3dPoint] = CarSources.wheels,
                       seed: Long = 0, ofEngine: SoundBus | Null = null, ofTyres: SoundBus | Null = null, ofBody: SoundBus | Null = null) {
  val engine: EngineVoice = new EngineVoice(engineSound, seed)
  /** silent until they are told a gear, revolutions and a load */
  val gears: GearVoice = new GearVoice(gearSound)
  /** in the order of `wheels`, each of a tone of its own */
  val tyres: ArraySeq[TyreVoice] = wheels.indices.to(ArraySeq).map(i => new TyreVoice(CarSources.tuned(tyreSound, i), 1000 * seed + 100 * (i + 1)))
  private var ofTyre = tyreSound
  private var ofPipe = pipeSides
  val sources: ArraySeq[VoiceSources] =
    new VoiceSources(world, engine, engineSound.places(bonnet, exhaust, pipeSides), ofEngine, radius = 0.4) +:
      new VoiceSources(world, gears, ArraySeq(VoicePlace(0, gearbox, gearSound.mostDb)), ofEngine, reach = 200) +:
      new VoiceSources(world, engine, engineSound.bodyPlaces(floor), ofBody, reach = 30, hasEcho = false) +:
      tyres.zip(wheels).map((tyre, wheel) => new VoiceSources(world, tyre, ArraySeq(VoicePlace(0, wheel, tyreSound.mostDb)), ofTyres))

  /** of all of them, before each gets its own tone; while they play, too */
  def tyre: TyreSound = ofTyre

  def tyre_=(told: TyreSound): Unit = {
    ofTyre = told
    for ((voice, i) <- tyres.zipWithIndex) voice.sound = CarSources.tuned(told, i)
  }

  /** how much softer the exhaust is ahead of the car than behind it; while it plays, too */
  def pipe: Directivity = ofPipe

  def pipe_=(told: Directivity): Unit = {
    ofPipe = told
    for (source <- sources.head.sources if source.output == EngineVoice.exhaust) source.directivity = told
  }

  /** Once a frame, before `next` of the world: [[VoiceSources.follow]].
   *
   * @param tyreEchoDb how much louder walls get the tyres than who listens: as much as their bus is turned down for a seat, for the body is between. The engine needs none */
  def follow(pose: Pga3dMotor, isCarried: Boolean = false, tyreEchoDb: Double = 0): Unit =
    // the tyres are the last ones
    for (i <- sources.indices) sources(i).follow(pose, isCarried, echoDb = if (i < sources.size - tyres.size) 0 else tyreEchoDb)

  /** for good, fading in 20 ms */
  def stop(): Unit = sources.foreach(_.stop())
}


object CarSources {
  /** of a car of 2.5 m between its axles: the front ones first, the left one before the right one */
  val wheels: ArraySeq[Pga3dPoint] = for (z <- ArraySeq(1.25, -1.25); x <- ArraySeq(0.75, -0.75)) yield Pga3dPoint(x, 0.05, z)
  private val floor = Pga3dPoint(0, 0.3, -0.2)
  /** four of one tone would beat */
  private val tones = ArraySeq(1245.0, 1365.0, 1120.0, 1500.0).map(_ / 1300)

  private def tuned(sound: TyreSound, wheel: Int): TyreSound = sound.copy(squealHertz = sound.squealHertz * tones(wheel % tones.size))
}
