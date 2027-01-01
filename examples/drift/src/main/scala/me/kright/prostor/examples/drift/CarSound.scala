package me.kright.prostor.examples.drift

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.examples.town.RoadSurface
import me.kright.prostor.sound.{Compressor, SoundBus, SoundLevel, SoundWorld}
import me.kright.prostor.voices.{CarSources, RoadSound, VoiceSources, WindVoice}

import scala.collection.immutable.ArraySeq

/** What is heard of the roadster: the air drawn in at the bonnet, the exhaust, the gears, each tyre, and the wind at the head of who rides with it.
 *
 * @param gearbox makes its step before [[follow]]
 * @param surface of the ground, by x and z */
final class CarSound(world: SoundWorld, val gearbox: Gearbox, surface: (Double, Double) => RoadSurface, first: CarTuning = CarTuning()) {
  val engine: SoundBus = new SoundBus("engine", world.outside)
  val tyres: SoundBus = new SoundBus("tyres", world.outside)
  val wind: SoundBus = new SoundBus("wind", world.outside)
  world.echoBus = new SoundBus("walls", world.outside)

  // A tunnel is up to 16 dB louder than a street, and the wind of a fast ride shakes the ear at 60 Hz: as an eye does, it gets used to both within a second. A slow ride in the open is not changed.
  world.outside.effects = ArraySeq(new Compressor(fromDb = -15, ratio = 20, byDb = 0, attack = 0.3, release = 2))

  private var told = first
  private val car = new CarSources(world, first.engine, first.tyre, first.gears, bonnet = CarSound.bonnet, exhaust = CarSound.pipe, pipeSides = first.pipe, wheels = CarSound.wheels, ofEngine = engine, ofTyres = tyres, ofBody = engine)
  private val air = new WindVoice(first.wind)
  private val atHead = new VoiceSources(world, air, WindVoice.places(), wind, hasEcho = false)
  private var shown = DriftView.behind

  def tuning: CarTuning = told

  def tuning_=(next: CarTuning): Unit = {
    told = next
    car.engine.sound = next.engine
    car.tyre = next.tyre
    car.gears.sound = next.gears
    car.pipe = next.pipe
    air.sound = next.wind
  }

  /** Once a frame: all goes to its place, and `next` of the world is called.
   *
   * @param pose as the car is seen
   * @param head of who listens
   * @param dt   0 is a pause */
  def follow(drive: SlidingCar, pose: Pga3dMotor, head: Pga3dMotor, view: DriftView, dt: Double): Unit = {
    // another engine idles and is at its limit where the gearbox is
    car.engine.rpm = told.engine.idleRpm + (gearbox.turns - Gearbox.idling) / (Gearbox.limit - Gearbox.idling) * (told.engine.limitRpm - told.engine.idleRpm)
    car.engine.throttle = gearbox.load
    car.engine.load = gearbox.load
    // a car that rolls with the pedal up drives its engine, the harder the faster that has to turn
    val braking = CarSound.braking * gearbox.turns / Gearbox.limit
    car.gears.rpm = Gearbox.shaftOf(drive.driven)
    car.gears.load = (gearbox.load - (1 - gearbox.load) * braking) * drive.clutch
    car.gears.gear = if (drive.clutch == 0) 0 else if (drive.driven < 0) -1 else gearbox.gear
    for ((tyre, wheel) <- car.tyres.zip(Roadster.wheels)) {
      val contact = pose.sandwich(Pga3dPoint(wheel.x, 0.05, wheel.z)).toPoint
      tyre.rolling = if (wheel.isFront) drive.velocity.antiDotI(pose.axisZ) else drive.driven
      tyre.slip = drive.slideOf(wheel).norm
      tyre.load = drive.loadOf(wheel)
      tyre.road = CarSound.roadOf(surface(contact.x, contact.z))
    }

    val isCut = view != shown
    shown = view
    val isInside = view == DriftView.seat
    // who only stands there has no wind of their own
    air.speed = if (view == DriftView.aside) 0 else drive.velocity.norm
    // as an exposure: who stands some metres away hears less, and turns it up
    world.fullScaleDb = if (isInside) 112 else if (view == DriftView.behind) 106 else 90
    tyres.gain = SoundLevel.gain(if (isInside) -told.sillsDb else 0)
    // a camera has its microphone in a fur
    wind.gain = if (isInside) 1 else 0.2
    // a camera that goes round the car rides with it: its turns are not to bend the tone of the engine
    car.follow(pose, isCarried = view != DriftView.aside, tyreEchoDb = if (isInside) told.sillsDb else 0)
    atHead.follow(head, isCarried = true)
    world.next(dt, head, isCut)
  }
}


object CarSound {
  /** what a player may make louder or softer */
  val buses: ArraySeq[String] = ArraySeq("master", "engine", "tyres", "wind", "walls")
  /** of what the engine pulls with, by which it brakes at its limit */
  private inline val braking = 0.3
  private val bonnet = Pga3dPoint(0.2, 0.6, 1.1)
  private val pipe = Pga3dPoint(-0.45, 0.3, -1.95)
  private val wheels = Roadster.wheels.map(wheel => Pga3dPoint(wheel.x, 0.05, wheel.z))

  private def roadOf(surface: RoadSurface): RoadSound = surface match {
    case RoadSurface.Setts => RoadSound.setts
    case RoadSurface.Asphalt | RoadSurface.Slabs => RoadSound.asphalt
    case RoadSurface.Grass => RoadSound.grass
  }
}
