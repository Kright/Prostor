package me.kright.prostor.examples.drift

/** Revolutions, load and gears of the engine for the ear and the dial: the car is driven without them, but for the clutch that is let go. Its driver has no lever. */
final class Gearbox {
  private var number = 1
  private var turning = Gearbox.idling
  private var pulling = 0.0
  private var shown = Gearbox.idling
  /** seconds since the last change */
  private var since = 1.0
  /** the limiter has cut the fuel */
  private var isCut = false

  /** 1 to 6, for the way back too */
  def gear: Int = number

  /** of the engine in a minute */
  def turns: Double = turning

  /** where the needle of the dial stands: it has a weight, and swings to [[turns]] in a tenth of a second */
  def needle: Double = shown

  /** how hard it pulls, 0 to 1 */
  def load: Double = pulling

  /** m/s, of the rear wheels, were they to turn as the engine does now */
  def speed: Double = turning / Gearbox.turnsOf(1, number)

  /** once a frame, after the steps of the car */
  def follow(car: SlidingCar, dt: Double): Unit = {
    // it is in no gear then, and sets off in the first
    if (car.clutch == 0 && car.isStanding) number = 1
    step(car.driven, car.throttle, dt, car.clutch)
  }

  /** @param driven   m/s, of the rubber of the rear wheels
   * @param throttle 0 to 1
   * @param clutch   of the car */
  def step(driven: Double, throttle: Double, dt: Double, clutch: Double = 1): Unit = {
    since += dt
    val wasCut = isCut
    val speed = Math.abs(driven)
    if (since > Gearbox.leastSeconds && clutch == 1) {
      val back = if (throttle > 0) Gearbox.backByPull else Gearbox.backByItself
      if (number < Gearbox.ratios.length && throttle > 0 && Gearbox.turnsOf(speed, number) > Gearbox.most) change(number + 1)
      else if (number > 1 && Gearbox.turnsOf(speed, number - 1) < back) change(number - 1)
    }
    val isBetween = since < Gearbox.changing
    // wheels that stand still do not stop the engine: the clutch is pressed
    val target = Math.clamp(Gearbox.turnsOf(speed, number), Gearbox.idling, Gearbox.limit)
    if (clutch < 1) turnAlone(throttle, dt) else isCut = false
    turning += (target - turning) * (1 - Math.exp(-(if (target > turning) 9 else 12) * dt * clutch))
    shown += (turning - shown) * (1 - Math.exp(-14 * dt))
    val asked = if (isBetween || isCut) 0 else throttle
    // a limiter takes the fuel from one firing to the next, a foot is slower
    pulling = if (isCut || wasCut) asked else pulling + (asked - pulling) * (1 - Math.exp(-18 * dt))
  }

  /** By the throttle against its own friction, up to the limiter, which cuts the fuel until the engine has lost some of its turns. */
  private def turnAlone(throttle: Double, dt: Double): Unit = {
    val steps = Math.ceil(dt / Gearbox.longestStep).toInt
    for (_ <- 0 until steps) {
      isCut = turning >= Gearbox.limit || (isCut && turning > Gearbox.limit - Gearbox.lostByCut)
      val gained = (if (isCut) 0 else Gearbox.gain * throttle) - Gearbox.friction - Gearbox.frictionOfTurns * turning
      turning = Math.clamp(turning + gained * dt / steps, Gearbox.idling, Gearbox.limit)
    }
  }

  private def change(to: Int): Unit = {
    number = to
    since = 0
  }
}


object Gearbox {
  /** in a minute */
  val idling = 850.0
  /** where the next gear comes, and where its fuel is cut */
  val most = 6900.0
  val limit = 7500.0
  /** The gear below comes when it would turn no faster than that: under a foot on the pedal, and without. */
  private inline val backByPull = 5000.0
  private inline val backByItself = 2600.0
  /** seconds: the pedal is up and the engine comes to the next gear; and until another change */
  private inline val changing = 0.16
  private inline val leastSeconds = 0.5
  /** Of an engine that turns alone, turns in a minute for each second: by all of the throttle, and what it loses at any speed and by each of its turns. */
  private inline val gain = 14_500.0
  private inline val friction = 2500.0
  private inline val frictionOfTurns = 0.5
  /** turns: ten cuts in a second */
  private inline val lostByCut = 350.0
  /** seconds */
  private inline val longestStep = 0.004
  /** turns of the drive shaft to one of the wheels */
  private inline val axle = 3.9
  /** turns of the engine to one of the wheels, with the axle */
  private val ratios = Array(14.6, 8.6, 5.9, 4.6, 3.7, 2.9)

  /** @param driven m/s, of the rubber of the rear wheels
   * @return turns of the drive shaft in a minute */
  def shaftOf(driven: Double): Double = driven / Roadster.wheelRadius * 60 / (2 * Math.PI) * axle

  private def turnsOf(speed: Double, gear: Int): Double = speed / Roadster.wheelRadius * 60 / (2 * Math.PI) * ratios(gear - 1)
}
