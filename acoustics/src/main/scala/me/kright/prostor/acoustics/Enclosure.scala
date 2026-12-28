package me.kright.prostor.acoustics

import me.kright.prostor.acoustics.PhononSimulator.bands

/** What the rays tell of the place around the listener beyond their responses: how a sound dies away after them, for [[EchoTail]], and which box or tube would hum as it does, for [[Hum]]. The thread
 * of the rays writes, the mixer reads. */
private[acoustics] final class Enclosure(simulator: PhononSimulator, places: Int) {
  /** Three parts, each with a number for each band: the rates at which its energy dies, a second; what all that rings is multiplied with; and for each place what its sounds are, before. */
  val tail: SharedNumbers = new SharedNumbers(Enclosure.tailNumbers(places))
  /** in the order of [[Hum]] */
  val room: SharedNumbers = new SharedNumbers(Hum.numbers)

  private val before = new FlyingPart(simulator, from = 0.25, until = 0.55)
  private val after = new FlyingPart(simulator, from = 0.6, until = 0.95)
  private val toldTail = new Array[Double](Enclosure.tailNumbers(places))
  private val toldRoom = new Array[Double](Hum.numbers)
  /** of each band of each place, as the response ends, a second */
  private val energies = new Array[Double](places * bands)
  /** a mean over some runs, the more a run counts the more closed the place was */
  private var closure, weight = 0.0
  /** weighted: metres, in the world, of the middle of what flies, and m² around it */
  private var x, y, z, xx, yy, zz, xz = 0.0

  /** After a run.
   *
   * @param isElsewhere nothing of the last run holds
   * @param isUsed      of each place
   * @param isNew       of each, that another sound has it */
  def look(listenerX: Double, listenerY: Double, listenerZ: Double, isElsewhere: Boolean, isUsed: Array[Boolean], isNew: Array[Boolean]): Unit = {
    val part = if (isElsewhere) 1.0 else Enclosure.following
    closure += (simulator.closure - closure) * part
    val falling = Enclosure.following * simulator.closure + Enclosure.falling * (1 - simulator.closure)
    before.follow(part)
    after.follow(part)
    // a tube fills on, so in it the same energy grows thinner: as 1 / t, and slower where walls scatter
    val thinning = if (before.volume <= 0) 0.0 else Math.clamp(Math.log(after.volume / before.volume) / Math.log(after.middle / before.middle), 0.0, 1.0)
    val end = simulator.seconds + EchoTail.lateness
    for (band <- 0 until bands) {
      val apart = after.middle - before.middle
      val closed = Enclosure.rate(before.energy(band), after.energy(band), apart)
      // who leaves a tunnel takes nothing of it along: both means fall alike then, and would tell of it for long
      val open = Enclosure.rate(before.lastEnergy(band), after.lastEnergy(band), apart)
      val rate = closed + Math.max(open - closed, 0.0) * (1 - closure) + PhononSimulator.airRates(band)
      toldTail(Enclosure.rates + band) = rate + thinning / (Enclosure.middleOfTail * simulator.seconds)
      for (place <- 0 until places) {
        val i = place * bands + band
        val found = if (isUsed(place)) after.heard(place, band, rate + thinning / after.middle, at = end) else 0
        val isQuick = isNew(place) || isElsewhere || !isUsed(place)
        energies(i) += (found - energies(i)) * (if (isQuick) 1.0 else if (found < energies(i)) falling else part)
      }
      val most = (0 until places).map(place => energies(place * bands + band)).max
      toldTail(Enclosure.gains + band) = Math.sqrt(most / EchoTail.power)
      for (place <- 0 until places) toldTail(Enclosure.shares + place * bands + band) = if (most > 0) Math.sqrt(energies(place * bands + band) / most) else 0
    }
    tail.write(toldTail)
    toldRoom(Hum.closure) = closure
    lookAtRoom(listenerX, listenerY, listenerZ, isElsewhere)
    room.write(toldRoom)
  }

  private def lookAtRoom(listenerX: Double, listenerY: Double, listenerZ: Double, isElsewhere: Boolean): Unit = {
    // what has found a way out soon flies far away from it, but there is little of that, and at first none
    val flying = simulator.flights.indices.filter(simulator.flights(_).share > 0)
    def weightOf(time: Int): Double = Math.pow(simulator.flights(time).share, 2) * Math.exp(-time * PhononSimulator.apart / Enclosure.sizesSeconds)
    val all = flying.map(weightOf).sum
    if (all <= 0) return

    def mean(number: Flight => Double): Double = flying.map(time => weightOf(time) * number(simulator.flights(time))).sum / all
    val old = if (isElsewhere) 0.0 else 1 - Enclosure.followingRoom
    val fresh = Math.pow(simulator.closure, 3) + Enclosure.least
    weight = weight * old + fresh
    x = x * old + (listenerX + mean(_.middle(0))) * fresh
    y = y * old + (listenerY + mean(_.middle(1))) * fresh
    z = z * old + (listenerZ + mean(_.middle(2))) * fresh
    xx = xx * old + mean(_.spread(0)) * fresh
    yy = yy * old + mean(_.spread(1)) * fresh
    zz = zz * old + mean(_.spread(2)) * fresh
    xz = xz * old + mean(_.spread(4)) * fresh
    toldRoom(Hum.rate) = Enclosure.rate(before.energy(0), after.energy(0), after.middle - before.middle)
    toldRoom(Hum.x) = x / weight
    toldRoom(Hum.y) = y / weight
    toldRoom(Hum.z) = z / weight
    toldRoom(Hum.height) = Enclosure.length(yy / weight)

    // floors lie, so of three axes one is known. The others keep their names, or a tone would jump when a square room seems longer the other way.
    val turn = Math.atan2(2 * xz, xx - zz) / 2
    val quarters = Math.round((toldRoom(Hum.turn) - turn) / (Math.PI / 2))
    toldRoom(Hum.turn) = turn + quarters * Math.PI / 2
    val (sin, cos) = (Math.sin(toldRoom(Hum.turn)), Math.cos(toldRoom(Hum.turn)))
    toldRoom(Hum.length) = Enclosure.length((xx * cos * cos + 2 * xz * sin * cos + zz * sin * sin) / weight)
    toldRoom(Hum.width) = Enclosure.length((xx * sin * sin - 2 * xz * sin * cos + zz * cos * cos) / weight)
  }
}


private[acoustics] object Enclosure {
  /** where the parts of [[Enclosure.tail]] begin */
  inline val rates = 0
  inline val gains = 3
  inline val shares = 6

  def tailNumbers(places: Int): Int = shares + places * bands

  /** of a run, every 150 ms: 0.3 s for the most of a change, at 30 m/s nine metres */
  private inline val following = 0.4
  /** in the open, 6 dB of a run: who has left a tunnel does not hear it for long */
  private inline val falling = 0.75
  /** lengths are tones, and those shall not waver */
  private inline val followingRoom = 0.15
  /** after the sound, when it has filled a room and is not yet gone from a tunnel */
  private inline val sizesSeconds = 0.1
  /** what an open place counts beside a closed one */
  private inline val least = 1e-3
  /** a second */
  private inline val slowest = 0.5
  private inline val fastest = 50.0
  /** of a response: most of what is heard of a tail is over by then */
  private inline val middleOfTail = 1.5

  /** a second, of what dies as e to its power */
  private def rate(from: Double, to: Double, seconds: Double): Double = if (to <= 0) fastest else Math.clamp(Math.log(from / to) / seconds, slowest, fastest)

  private def length(meanSquare: Double): Double = Math.sqrt(12 * Math.max(meanSquare, 0))
}
