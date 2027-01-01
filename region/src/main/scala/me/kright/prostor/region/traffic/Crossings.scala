package me.kright.prostor.region.traffic

/** Who may go over which turn of a [[TrafficNet]]. A car takes all turns up to the next place where it can stand, so none stops on a crossing, and holds each until its rear has left it. While it does nobody gets a turn that crosses it.
 *
 * Who comes along a turn of a lower [[TrafficNet.rank]], round a ring or straight on by a main street, is waited for before one asks for a turn itself. All in flat arrays, without garbage. */
final class Crossings(net: TrafficNet, cars: Int) {
  import Crossings.*

  /** seconds since the first car */
  var clock: Double = 0
  /** by car: the turns that it holds, -1 for none, and how far it has gone since the end of each, -1 before that */
  private val held: Array[Int] = Array.fill(cars * most)(-1)
  private val gone: Array[Double] = Array.fill(cars * most)(-1.0)
  /** by turn: how many hold it, and when somebody has last been on the way to it */
  private val holders: Array[Int] = new Array(net.ways)
  private val awaited: Array[Double] = Array.fill(net.ways)(Double.NegativeInfinity)
  /** who has waited too long goes before all others: by turn, and by car the turns; -1 for none */
  private val claimant: Array[Int] = Array.fill(net.ways)(-1)
  private val claims: Array[Int] = Array.fill(cars * most)(-1)

  def holds(car: Int, turn: Int): Boolean = slotOf(car, turn) >= 0

  def isGreen(turn: Int): Boolean = {
    val begins = net.green(turn)
    begins.isNaN || {
      val since = (clock - begins) / cycle
      (since - Math.floor(since)) * cycle < green
    }
  }

  /** whether nobody is on what crosses it, nor comes there before one who has to wait */
  def isFree(car: Int, turn: Int): Boolean = {
    val first = claimant(turn)
    var isFree = first < 0 || first == car
    var i = net.foeFirst(turn)
    while (isFree && i < net.foeFirst(turn + 1)) {
      val foe = net.foes(i)
      val others = claimant(foe)
      isFree = holders(foe) == (if (holds(car, foe)) 1 else 0) && (others < 0 || others == car) &&
        (first == car || net.rank(foe) >= net.rank(turn) || clock - awaited(foe) > 0.2)
      i += 1
    }
    isFree
  }

  /** one is there within seconds and will not wait */
  def await(turn: Int): Unit = awaited(turn) = clock

  def take(car: Int, turn: Int): Unit = {
    val slot = slotOf(car, -1)
    if (slot >= 0 && !holds(car, turn)) {
      held(slot) = turn
      gone(slot) = -1
      holders(turn) += 1
    }
  }

  /** Asks for all turns that a car needs at once, for two who have a part each would wait for each other.
   *
   * @param route the turns, each second one of `from until end` */
  def claim(car: Int, route: Array[Int], from: Int, end: Int): Unit = if (claims(car * most) < 0) {
    var isFirst = true
    var i = from
    while (i < end) {
      isFirst &&= claimant(route(i)) < 0 && !isFoeClaimed(route(i))
      i += 2
    }
    if (isFirst) {
      i = from
      while (i < end) {
        claimant(route(i)) = car
        claims(car * most + (i - from) / 2) = route(i)
        i += 2
      }
    }
  }

  def giveUp(car: Int): Unit = {
    var slot = car * most
    while (slot < (car + 1) * most && claims(slot) >= 0) {
      claimant(claims(slot)) = -1
      claims(slot) = -1
      slot += 1
    }
  }

  private def isFoeClaimed(turn: Int): Boolean = {
    var i = net.foeFirst(turn)
    while (i < net.foeFirst(turn + 1) && claimant(net.foes(i)) < 0) i += 1
    i < net.foeFirst(turn + 1)
  }

  /** The axle in front has come to the end of a turn, and is so far behind it now. */
  def passed(car: Int, turn: Int, metres: Double): Unit = {
    val slot = slotOf(car, turn)
    if (slot >= 0) gone(slot) = metres
  }

  /** @param behind metres from the axle in front to the rear */
  def advance(car: Int, metres: Double, behind: Double): Unit = {
    var slot = car * most
    while (slot < (car + 1) * most) {
      if (held(slot) >= 0 && gone(slot) >= 0) {
        gone(slot) += metres
        if (gone(slot) > behind) release(slot)
      }
      slot += 1
    }
  }

  def leave(car: Int): Unit = {
    giveUp(car)
    var slot = car * most
    while (slot < (car + 1) * most) {
      if (held(slot) >= 0) release(slot)
      slot += 1
    }
  }

  /** for a car that goes on in another net
   *
   * @param other the crossings of that, `numberOf` a turn there or -1 */
  def moveTo(other: Crossings, car: Int, numberOf: Int => Int): Unit =
    for (slot <- car * most until (car + 1) * most if held(slot) >= 0; turn = numberOf(held(slot)) if turn >= 0) {
      other.take(car, turn)
      other.passed(car, turn, gone(slot))
    }

  private def release(slot: Int): Unit = {
    holders(held(slot)) -= 1
    held(slot) = -1
    gone(slot) = -1
  }

  private def slotOf(car: Int, turn: Int): Int = {
    var slot = car * most
    while (slot < (car + 1) * most && held(slot) != turn) slot += 1
    if (slot < (car + 1) * most) slot else -1
  }
}


object Crossings {
  /** turns that a car holds at once */
  inline val most = 8
  /** the [[TrafficNet.rank]] of who comes to a ring */
  val intoRing: Int = 100
  /** seconds of a light, from green to green, and how long it is green for one of two streets */
  val cycle: Double = 44
  val green: Double = 18
}
