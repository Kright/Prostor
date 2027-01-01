package me.kright.prostor.examples.islands

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint}
import me.kright.prostor.sound.*
import me.kright.prostor.voices.*

import scala.collection.immutable.ArraySeq

/** What is heard of the plane: its engine and propeller, the wind at the head of who follows it, each wheel on the ground, and the blows of a touch and of a crash. */
final class PlaneSound(world: SoundWorld, ground: Archipelago) {
  val engine: SoundBus = new SoundBus("engine", world.outside)
  val wind: SoundBus = new SoundBus("wind", world.outside)
  /** what touches the ground */
  val wheels: SoundBus = new SoundBus("wheels", world.outside)

  val shaft = new Shaft
  private val nine = new EngineVoice(PlaneSound.nine)
  private val propeller = new PropellerVoice(PlaneSound.blades)
  private val air = new WindVoice(PlaneSound.air)
  private val ofEngine = new VoiceSources(world, nine, PlaneSound.nine.places(bonnet = PlaneSound.pipes, exhaustEnd = PlaneSound.pipes, Directivity.none), engine, radius = 1, PlaneSound.reach)
  private val ofPropeller = new VoiceSources(world, propeller, ArraySeq(VoicePlace(0, PlaneSound.hub, propeller.sound.mostDb)), engine, radius = 1.5, PlaneSound.reach)
  private val atHead = new VoiceSources(world, air, WindVoice.places(levelDb = 92), wind, radius = 0.3, PlaneSound.reach)
  /** in the order of [[Undercarriage.wheels]] */
  private val rolling = ArraySeq(41L, 42L, 43L).map { seed =>
    val wheel = new TyreVoice(PlaneSound.wheel, seed)
    (voice = wheel, source = world.add(new SoundSource(wheel, Pga3dPoint(0, 0, 0), levelDb = 106, bus = wheels, radius = 0.5, reach = PlaneSound.reach)))
  }

  private var flown: Flight | Null = null
  private var lastBlow: SoundSource | Null = null
  private var didRide = true
  private var wasCrashed = false
  /** m/s, one frame ago: at a touch the wheels have taken some of it already */
  private var fell = 0.0
  /** seconds, of each wheel */
  private val inAir = new Array[Double](3)

  /** Once a frame: all goes to its place, and `next` of the world is called.
   *
   * @param pose  as the plane is seen
   * @param head  of who listens
   * @param rides whether they follow the plane, and do not stand somewhere
   * @param dt    of who listens, 0 is a pause */
  def follow(race: Race, pose: Pga3dMotor, head: Pga3dMotor, rides: Boolean, dt: Double): Unit = {
    val flight = race.flight
    val speed = flight.velocity.norm
    val isAnother = flown ne flight
    if (isAnother) begin(flight)
    val isCut = isAnother || didRide != rides
    didRide = rides

    if (race.isCrashed) shaft.halt(dt) else shaft.step(flight.stick.throttle, speed, dt)
    val throttle = if (race.isCrashed) 0 else flight.stick.throttle
    nine.rpm = shaft.turns
    nine.throttle = throttle
    nine.load = throttle
    propeller.rpm = shaft.turns
    propeller.load = shaft.load
    // a camera that goes round the plane rides with it: its turns are not to bend the tone of the engine
    ofEngine.follow(pose, rides)
    ofPropeller.follow(pose, rides)
    val seen = pose.sandwich(PlaneSound.hub).toPoint - head.origin
    val along = seen.antiDotI(pose.axisZ) / Math.max(seen.norm, 0.1)
    propeller.aside = Math.sqrt(Math.max(0, 1 - along * along))

    air.speed = if (rides && !race.isCrashed) speed else 0
    atHead.follow(head, isCarried = true)
    roll(race, pose, speed, dt)
    if (race.isCrashed && !wasCrashed) fall(pose.origin)
    wasCrashed = race.isCrashed
    fell = -flight.velocity.y

    for (wheel <- rolling) wheel.source.isCarried = rides
    world.fullScaleDb = if (rides) 108 else 100
    world.next(dt, head, isCut)
  }

  private def begin(flight: Flight): Unit = {
    flown = flight
    if (lastBlow != null) lastBlow.nn.stop()
    shaft.beginAnew(flight.stick.throttle, flight.velocity.norm)
    wasCrashed = false
    java.util.Arrays.fill(inAir, 0)
  }

  private def roll(race: Race, pose: Pga3dMotor, speed: Double, dt: Double): Unit = {
    val wheels = race.flight.gear.nn.wheels
    val isRolling = !race.isCrashed
    for (i <- rolling.indices) {
      val wheel = wheels(i)
      val (voice, source) = rolling(i)
      source.place = pose.sandwich(wheel.hub).toPoint
      voice.rolling = speed
      voice.load = if (isRolling && wheel.isOnGround) wheel.load / PlaneSound.third else 0
      voice.road = if (PlaneSound.isOnStrip(source.place)) PlaneSound.strip else PlaneSound.grass
      if (wheel.isOnGround) {
        if (isRolling && inAir(i) > PlaneSound.leastHop && speed > PlaneSound.leastSpeed) {
          val hardness = 20 * Math.log10(Math.clamp(fell, 0.3, 4.0))
          strike(Knocks.touch, source.place, levelDb = 104 + hardness - (if (wheel.steers) 8 else 0))
        }
        inAir(i) = 0
      } else inAir(i) += dt
    }
  }

  private def fall(place: Pga3dPoint): Unit =
    if (ground.hills.height(place.x, place.z) < 0) strike(Knocks.splash, place, levelDb = 126) else strike(Knocks.crash, place, levelDb = 128)

  private def strike(clip: SoundClip, place: Pga3dPoint, levelDb: Double): Unit =
    lastBlow = world.play(clip, place, levelDb, bus = wheels, radius = 1, reach = PlaneSound.reach)
}


object PlaneSound {
  /** what a player may make louder or softer */
  val buses: ArraySeq[String] = ArraySeq("master", "engine", "wheels", "wind")
  /** metres */
  private inline val reach = 3000.0
  /** Nine cylinders round a shaft fire 4.5 times in a turn, each through a short pipe of its own without wool: a rumble of all nine under the tone, brighter than a car. */
  val nine: EngineSound = EngineSound(
    firings = ArraySeq(0.0, 0.113, 0.221, 0.335, 0.442, 0.558, 0.665, 0.779, 0.888),
    exhaust = DuctSound(levelDb = 120, strengths = ArraySeq(1.0, 0.82, 1.12, 0.93, 1.2, 0.78, 1.05, 0.88, 1.16),
      rings = ArraySeq(RingSound(95, 1.2), RingSound(190, 0.9, 0.9), RingSound(370, 0.9, 0.7), RingSound(740, 1.0, 0.45), RingSound(1500, 1.2, 0.25)),
      silencer = 3500, noise = 0.7, noiseHertz = 1500, noiseOctaves = 2.5, closed = 0.25),
    intake = DuctSound.none, block = BlockSound(levelDb = 82, valvesHertz = 2800, silencer = 3500), body = BodySound.none,
    attack = 0.0006, hum = 0, unevenness = 0.08, stumble = 0.13, wander = 0.003, idleRpm = Shaft.idling, limitRpm = Shaft.most, idleLiftDb = 8.7, cruiseRpm = 2280)
  val blades: PropellerSound = PropellerSound(blades = ArraySeq(1.0, 0.94), radius = 1.4)
  /** about as loud as at the camera behind a car; without the rumble of a windscreen, which would lie over that of the engine */
  private val air = WindSound(levelDb = 60, at = 30, power = 3, buffeting = 0.55, silencer = 3000)
  /** its leg and the skin over it rumble more than its tyre hums; it squeals at the touch alone, by [[Knocks]] */
  private val wheel = TyreSound(rollDb = 84.1, humHertz = 550, humOctaves = 2.5, rings = ArraySeq(RingSound(48, 0.8, 1.5), RingSound(175, 0.7, 2.5)))
  private val strip = RoadSound(squeal = 0, hum = 0.6, bumps = 0.8)
  private val grass = strip.copy(bumps = 2.2)
  /** around the cowling, and the middle of the propeller */
  private val pipes = Pga3dPoint(0, -0.3, 1.4)
  private val hub = Pga3dPoint(0, 0, 2.62)
  /** newtons on a wheel that make its rumble the usual one */
  private val third = 1400 * Flight.gravity / 3
  /** seconds in the air after which a wheel touches again, and does not only shake */
  private inline val leastHop = 0.25
  /** m/s, under which no tyre squeals */
  private inline val leastSpeed = 12.0

  private def isOnStrip(place: Pga3dPoint): Boolean = {
    val on = Archipelago.runway.placeOf(place)
    Math.abs(on.along) < Archipelago.runway.length / 2 && Math.abs(on.aside) < Archipelago.runway.width / 2
  }
}
