package me.kright.prostor.region.traffic

/** Cars that drive over a [[TrafficNet]]: each follows its lane and the car ahead, chooses its turns, and waits at a crossing until it may go over it to where it can stand: [[Crossings]].
 *
 * All is in flat arrays and [[follow]] makes no garbage. The place of a car is that of the middle of its front axle; its rear axle is drawn after it, so it turns as a car does.
 *
 * @param count   of cars at most
 * @param onMetre how many are wanted on a metre of a lane of weight 1
 * @param front  by car: metres from the front axle to the bumper ahead
 * @param base   between its axles
 * @param length of all of it
 * @param apart  metres from one that is put anew to the next that goes the same way, whichever lane it is on
 * @param isOnRoad whether they mind the bodies of others on lanes that come near to their own: [[CarBodies]] */
final class Traffic(startNet: TrafficNet, val count: Int, onMetre: Double, val front: Array[Double], val base: Array[Double], val length: Array[Double], seed: Long, apart: Double = 0, isOnRoad: Boolean = false) {
  import Traffic.*

  private var streets = startNet
  val x, y, z, rearX, rearZ, speed, slope: Array[Double] = new Array(count)
  /** -1 while it is nowhere */
  val way: Array[Int] = Array.fill(count)(-1)
  /** metres from the beginning of its way */
  val along: Array[Double] = new Array(count)
  /** Metres of free way before the bumper, if there is something that is not of this net; infinite else. For who follows two nets that cross. */
  val free: Array[Double] = Array.fill(count)(Double.PositiveInfinity)
  /** by how much each is faster than the others, or slower */
  val pace: Array[Double] = Array.fill(count)(1.0)
  /** where each looks for a new place: cars are taken away and put anew only farther from the eye than `hiddenFrom`, and not farther than `seenTo`, metres */
  var hiddenFrom = 260.0
  var seenTo = 2200.0
  /** how many there are now */
  var present = 0
  /** how often each has been put anew */
  val lives: Array[Int] = new Array(count)

  /** the point of its way that it has passed */
  private val point = new Array[Int](count)
  /** the ways after its own, [[Traffic.planned]] of them, a turn after a lane and a lane after a turn; -1 behind the end of the net */
  private val route = Array.fill(count * planned)(-1)
  /** seconds that it has stood before a turn, and behind who is on another lane */
  private val waited, blocked = new Array[Double](count)
  /** on the same way */
  private val ahead, behind = Array.fill(count)(-1)
  /** the last to come on a way */
  private var last = Array.fill(net.ways)(-1)
  private var crossings = new Crossings(net, count)
  private val bodies: CarBodies | Null = if (isOnRoad) new CarBodies(this) else null
  private val detours = new Detours(this)
  private var isFilled = false
  private var random = seed | 1
  /** lanes around the eye, the sums of their weights, how many, and where the eye was */
  private var nearLanes = new Array[Int](net.ways)
  private var nearTo = new Array[Double](net.ways)
  private var nearCount = 0
  private var (nearX, nearZ) = (Double.PositiveInfinity, 0.0)

  def net: TrafficNet = streets

  /** where a car looks, on the level: from its rear axle to the front one, of the length 1 */
  inline def wayX(car: Int): Double = (x(car) - rearX(car)) / base(car)

  inline def wayZ(car: Int): Double = (z(car) - rearZ(car)) / base(car)

  /** of a [[me.kright.prostor.model.Placement]] that looks there */
  def yaw(car: Int): Double = Math.atan2(-wayX(car), wayZ(car))

  /** metres: about that of a car, and of a bus or a lorry */
  def halfWidth(car: Int): Double = if (length(car) > 7) 1.25 else 0.9

  /** What is in their way and not of them: they brake before it, and go round what stands if there is a lane beside theirs and nobody comes on it. It stays until it is cleared. */
  def obstacles: TrafficObstacles = detours.told

  /** A car goes from the street for good; another one comes elsewhere. */
  def take(car: Int): Unit = if (way(car) >= 0) leave(car)

  /** From here on they drive on another net, that of the streets around another place: who is on a lane that both have goes on as if nothing were, others are taken away. */
  def moveTo(other: TrafficNet): Unit = {
    val old = streets
    val numbers = Array.tabulate(old.ways)(way => other.numberOf(old.keys(way)))
    val moved = way.map(before => if (before < 0) -1 else numbers(before))
    val newCrossings = new Crossings(other, count)
    newCrossings.clock = crossings.clock
    streets = other
    last = Array.fill(other.ways)(-1)
    nearLanes = new Array(other.ways)
    nearTo = new Array(other.ways)
    nearX = Double.PositiveInfinity
    present = 0
    for (car <- 0 until count) {
      ahead(car) = -1
      behind(car) = -1
      way(car) = -1
      var isKnown = true
      for (i <- car * planned until (car + 1) * planned) {
        isKnown &&= route(i) >= 0 && numbers(route(i)) >= 0
        route(i) = if (isKnown) numbers(route(i)) else -1
      }
      if (moved(car) >= 0) {
        link(car, moved(car), along(car))
        point(car) = other.pointAt(way(car), along(car))
        crossings.moveTo(newCrossings, car, numbers(_))
        plan(car)
      }
    }
    crossings = newCrossings
    if (present == 0) isFilled = false
  }

  /** @param eyeX where they are seen from; cars gather around it */
  def follow(dt: Double, eyeX: Double, eyeZ: Double): Unit = if (!net.isEmpty) {
    var left = Math.min(dt, 0.25)
    if (!isFilled) fill(eyeX, eyeZ)
    if (left <= 0) placeAll(eyeX, eyeZ)
    while (left > 1e-9) {
      val step = Math.min(left, 0.05)
      placeAll(eyeX, eyeZ)
      if (bodies != null) bodies.place()
      detours.place()
      crossings.clock += step
      var car = 0
      while (car < count) {
        if (way(car) >= 0) drive(car, step)
        car += 1
      }
      left -= step
    }
  }

  /** Puts all on the net as if they had driven for long, before the eye too: at the start, or after a jump of it. */
  def fill(eyeX: Double, eyeZ: Double): Unit = if (!net.isEmpty) {
    isFilled = true
    val before = hiddenFrom
    hiddenFrom = 0
    var tries = 0
    while (tries < 40) {
      if (bodies != null) bodies.place()
      placeAll(eyeX, eyeZ)
      tries += 1
    }
    hiddenFrom = before
  }

  private def placeAll(eyeX: Double, eyeZ: Double): Unit = {
    if (Math.abs(eyeX - nearX) + Math.abs(eyeZ - nearZ) > seenTo / 6) findNear(eyeX, eyeZ)
    val wanted = if (nearCount == 0) 0 else Math.min(count, Math.ceil(nearTo(nearCount - 1) * onMetre).toInt)
    var car = 0
    while (car < count) {
      if (way(car) >= 0) {
        val far = Math.abs(x(car) - eyeX) + Math.abs(z(car) - eyeZ)
        // one that has come to where its rails end goes when nobody looks
        if (far > 1.7 * seenTo || route(car * planned) < 0 && speed(car) < 0.1 && far > hiddenFrom) leave(car)
      }
      if (way(car) < 0 && present < wanted) put(car, eyeX, eyeZ)
      car += 1
    }
  }

  private def findNear(eyeX: Double, eyeZ: Double): Unit = {
    nearX = eyeX
    nearZ = eyeZ
    nearCount = 0
    var sum = 0.0
    var lane = 0
    while (lane < net.ways) {
      if (net.weight(lane) > 0) {
        val middle = (net.first(lane) + net.first(lane + 1)) / 2
        if (Math.abs(net.x(middle) - eyeX) + Math.abs(net.z(middle) - eyeZ) < 1.5 * seenTo) {
          sum += net.weight(lane)
          nearLanes(nearCount) = lane
          nearTo(nearCount) = sum
          nearCount += 1
        }
      }
      lane += 1
    }
  }

  private def put(car: Int, eyeX: Double, eyeZ: Double): Unit = {
    val found = java.util.Arrays.binarySearch(nearTo, 0, nearCount, nextRandom() * nearTo(nearCount - 1))
    val lane = nearLanes(Math.min(if (found >= 0) found else -found - 1, nearCount - 1))
    val end = net.length(lane)
    val from = length(car) - front(car)
    if (end > from + front(car) + 2 && !net.isTurn(lane)) {
      val here = from + nextRandom() * (end - from - front(car) - 1)
      val i = net.pointAt(lane, here)
      val share = (here - net.along(i)) / (net.along(i + 1) - net.along(i))
      val (placeX, placeZ) = (mix(net.x(i), net.x(i + 1), share), mix(net.z(i), net.z(i + 1), share))
      val far = Math.hypot(placeX - eyeX, placeZ - eyeZ)
      val metres = net.along(i + 1) - net.along(i)
      val (wayX, wayZ) = ((net.x(i + 1) - net.x(i)) / metres, (net.z(i + 1) - net.z(i)) / metres)
      if (far > hiddenFrom && far < seenTo && isAlone(placeX, placeZ, wayX, wayZ) && (bodies == null || !bodies.isTaken(placeX, placeZ, length(car) / 2 + 1)) && !detours.isTaken(placeX, placeZ) && enter(car, lane, here)) {
        point(car) = i
        along(car) = here
        x(car) = placeX
        z(car) = placeZ
        y(car) = mix(net.y(i), net.y(i + 1), share)
        rearX(car) = placeX - wayX * base(car)
        rearZ(car) = placeZ - wayZ * base(car)
        slope(car) = (net.y(i + 1) - net.y(i)) / metres
        speed(car) = Math.min(0.7 * net.most(i), Math.sqrt(TrafficNet.braking * Math.max(end - net.stop(lane) - here - front(car), 0)))
        waited(car) = 0
        blocked(car) = 0
        plan(car)
        lives(car) += 1
      }
    }
  }

  /** by [[apart]] */
  private def isAlone(placeX: Double, placeZ: Double, wayX: Double, wayZ: Double): Boolean = {
    var isFound = false
    var other = if (apart > 0) 0 else count
    while (!isFound && other < count) {
      isFound = way(other) >= 0 && Math.hypot(x(other) - placeX, z(other) - placeZ) < apart && (x(other) - rearX(other)) * wayX + (z(other) - rearZ(other)) * wayZ > 0
      other += 1
    }
    !isFound
  }

  /** @return false if there is no room among the others */
  private def enter(car: Int, lane: Int, here: Double): Boolean = {
    var (after, before) = (last(lane), -1)
    while (after >= 0 && along(after) < here) {
      before = after
      after = ahead(after)
    }
    val isRoom = (after < 0 || along(after) - length(after) + front(after) > here + front(car) + 4) && (before < 0 || along(before) + front(before) + 4 < here - length(car) + front(car))
    if (isRoom) link(car, lane, here)
    isRoom
  }

  private def link(car: Int, lane: Int, here: Double): Unit = {
    var (after, before) = (last(lane), -1)
    while (after >= 0 && along(after) < here) {
      before = after
      after = ahead(after)
    }
    way(car) = lane
    ahead(car) = after
    behind(car) = before
    if (after >= 0) behind(after) = car
    if (before >= 0) ahead(before) = car else last(lane) = car
    present += 1
  }

  private def leave(car: Int): Unit = {
    unlink(car)
    crossings.leave(car)
    java.util.Arrays.fill(route, car * planned, (car + 1) * planned, -1)
    way(car) = -1
    detours.forget(car)
    present -= 1
  }

  private def unlink(car: Int): Unit = {
    val (after, before) = (ahead(car), behind(car))
    if (after >= 0) behind(after) = before
    if (before >= 0) ahead(before) = after else last(way(car)) = after
    ahead(car) = -1
    behind(car) = -1
  }

  private def drive(car: Int, dt: Double): Unit = {
    val own = way(car)
    val rest = net.length(own) - along(car)
    val now = speed(car)
    val i = point(car)
    // what the street, a bend or a turn allows here
    val to = net.most(i + 1)
    val allowed = Math.min(Math.max(net.most(i), to), Math.sqrt(to * to + 2 * TrafficNet.braking * Math.max(net.along(i + 1) - along(car), 0)))
    var pull = Math.clamp((allowed * pace(car) - now) / 0.5, -3.5, 1.9)

    if (free(car) < 60) pull = Math.min(pull, behindOf(now, 0, free(car)))
    val leader = ahead(car)
    if (leader >= 0) pull = Math.min(pull, behindOf(now, speed(leader), rearOf(leader) - along(car) - front(car)))
    else pull = Math.min(pull, beyond(car, own, rest, now, dt))
    if (bodies != null && (net.isTurn(own) || rest < 25 || along(car) < length(car) + 8)) pull = Math.min(pull, besideOthers(car, own, now, dt))
    if (!detours.isIdle) pull = Math.min(pull, roundOthers(car, own, now, dt))
    speed(car) = Math.max(0, now + Math.max(pull, -7) * dt)
    go(car, speed(car) * dt, dt)
  }

  /** where its rear is on its way: less than 0 while that is on the one before */
  private inline def rearOf(car: Int): Double = along(car) + front(car) - length(car)

  /** m/s² for what is on the ways after its own: the next car, or a turn that it may not go over yet */
  private def beyond(car: Int, own: Int, rest: Double, now: Double, dt: Double): Double = {
    val reach = front(car) + 6 + now * now / (2 * TrafficNet.braking)
    var pull = Double.PositiveInfinity
    var toEnd = rest
    var before = own
    var i = car * planned
    var isGoing = true
    while (isGoing) {
      val after = if (i < (car + 1) * planned) route(i) else -1
      if (after < 0) {
        // where a net stops who comes to its end
        if (i < (car + 1) * planned && net.most(net.first(before + 1) - 1) == 0) pull = behindOf(now, 0, toEnd - front(car))
        isGoing = false
      } else {
        if (net.isTurn(after)) {
          val toStop = toEnd - net.stop(before)
          if (!crossings.holds(car, after) && toStop < reach) ask(car, i, now, dt)
          if (!crossings.holds(car, after)) {
            pull = behindOf(now, 0, toStop - front(car) + 1.2)
            isGoing = false
          }
          else if (toEnd < 5 + 3.2 * now) crossings.await(after)
        }
        val tail = last(after)
        if (isGoing && tail >= 0 && tail != car) {
          pull = behindOf(now, speed(tail), toEnd + rearOf(tail) - front(car))
          isGoing = false
        }
        toEnd += net.length(after)
        before = after
        i += 1
        if (toEnd > reach + 25) isGoing = false
      }
    }
    pull
  }

  /** the way at a place of [[route]], -1 where that ends and for a turn that it may not go over yet */
  private def openWay(car: Int, i: Int): Int = if (i < (car + 1) * planned && route(i) >= 0 && (!net.isTurn(route(i)) || crossings.holds(car, route(i)))) route(i) else -1

  /** m/s² for who is on another lane, but in the way */
  private def besideOthers(car: Int, own: Int, now: Double, dt: Double): Double = {
    val seen = bodies.nn
    val to = front(car) + 4 + 1.2 * now + now * now / (2 * TrafficNet.braking)
    seen.clear()
    var lane = own
    var i = point(car)
    var from = -along(car)
    var here = front(car)
    var k = car * planned
    while (lane >= 0 && here < to && !seen.isFull) {
      while (i + 2 < net.first(lane + 1) && from + net.along(i + 1) < here) i += 1
      if (from + net.length(lane) < here) {
        from += net.length(lane)
        lane = openWay(car, k)
        k += 1
        if (lane >= 0) i = net.first(lane)
      } else {
        val share = Math.max((here - from - net.along(i)) / (net.along(i + 1) - net.along(i)), 0)
        seen.add(mix(net.x(i), net.x(i + 1), share), mix(net.z(i), net.z(i + 1), share), here)
        here += 1.8
      }
    }
    val free = seen.free(car)
    if (now < 0.3 && free < 3) blocked(car) += dt else if (blocked(car) < patience) blocked(car) = 0
    if (blocked(car) >= patience) {
      // two who wait for each other: one goes on
      blocked(car) += dt
      if (blocked(car) > patience + 3) blocked(car) = 0
      Double.PositiveInfinity
    } else if (free < 60) behindOf(now, seen.speed, free) else Double.PositiveInfinity
  }

  /** m/s² for what is in the way and not of this net */
  private def roundOthers(car: Int, own: Int, now: Double, dt: Double): Double = {
    val reach = front(car) + 14 + 1.2 * now + now * now / (2 * TrafficNet.braking)
    if (!detours.isNear(car, reach)) return Double.PositiveInfinity
    detours.begin()
    var lane = own
    var i = point(car)
    var from = -along(car)
    var k = car * planned
    while (lane >= 0 && from + net.along(i) < reach) {
      detours.look(car, net.x(i), net.y(i), net.z(i), net.x(i + 1), net.z(i + 1), from + net.along(i))
      i += 1
      if (i + 1 == net.first(lane + 1)) {
        from += net.length(lane)
        lane = openWay(car, k)
        k += 1
        if (lane >= 0) i = net.first(lane)
      }
    }
    detours.end(car, now, dt)
  }

  /** For a turn, before one comes to it, and for those after it up to the next lane that has room for all of the car.
   *
   * @param from the place of the turn in [[route]] */
  private def ask(car: Int, from: Int, now: Double, dt: Double): Unit = {
    val end = (car + 1) * planned
    var isFree = true
    var hasRoom = true
    var isGreen = true
    var i = from
    var isGoing = true
    while (isGoing) {
      val (turn, lane) = (route(i), if (i + 1 < end) route(i + 1) else -1)
      if (i == from) isGreen = crossings.isGreen(turn)
      isFree &&= crossings.isFree(car, turn)
      i += 2
      if (lane < 0) isGoing = false else {
        val tail = last(lane)
        val stands = tail >= 0 && tail != car && speed(tail) < 3
        if (stands && rearOf(tail) < length(car) + 1.5) {
          hasRoom = false
          isGoing = false
        }
        // nobody comes into a ring that stands: it would never be empty again
        else if (net.rank(turn) == Crossings.intoRing && isRingFull(car, i)) {
          hasRoom = false
          isGoing = false
        }
        else if (stands || net.length(lane) - net.stop(lane) > length(car) + 1.5 || i >= end || route(i) < 0 || (i - from) / 2 >= Crossings.most - 1) isGoing = false
      }
    }
    if (!isGreen || !hasRoom) crossings.giveUp(car)
    if (isGreen && isFree && hasRoom) {
      crossings.giveUp(car)
      var k = from
      while (k < i) {
        crossings.take(car, route(k))
        k += 2
      }
      waited(car) = 0
    }
    else if (isGreen && now < 1) {
      waited(car) += dt
      if (waited(car) > (if (net.rank(route(from)) <= 1 && !hasRoom) 6 else 45)) {
        // nobody gets out of here: another way
        crossings.giveUp(car)
        java.util.Arrays.fill(route, from, end, -1)
        plan(car)
        waited(car) = 0
      }
      else if (hasRoom && waited(car) > (if (net.rank(route(from)) == Crossings.intoRing) 30 else 12)) crossings.claim(car, route, from, i)
    }
  }

  /** @param from the place in [[route]] of the first turn that is of the ring */
  private def isRingFull(car: Int, from: Int): Boolean = {
    var i = from
    var isFull = false
    while (!isFull && i < (car + 1) * planned && route(i) >= 0 && net.rank(route(i)) <= 1) {
      val tail = last(route(i - 1))
      isFull = tail >= 0 && speed(tail) < 1 && rearOf(tail) < 2 * length(car) + 3
      i += 2
    }
    isFull
  }

  private def go(car: Int, metres: Double, dt: Double): Unit = {
    along(car) += metres
    crossings.advance(car, metres, behind = length(car) - front(car) + 0.3)
    var own = way(car)
    while (own >= 0 && along(car) >= net.length(own)) {
      val after = route(car * planned)
      if (after < 0) {
        leave(car)
        own = -1
      } else {
        val over = along(car) - net.length(own)
        unlink(car)
        if (net.isTurn(own)) crossings.passed(car, own, over)
        own = after
        way(car) = after
        // the rear of who is ahead may still be before it
        val tail = last(after)
        ahead(car) = tail
        if (tail >= 0) behind(tail) = car
        last(after) = car
        along(car) = if (tail >= 0) Math.min(over, along(tail)) else over
        point(car) = net.first(after)
        System.arraycopy(route, car * planned + 1, route, car * planned, planned - 1)
        route((car + 1) * planned - 1) = -1
        plan(car)
      }
    }
    if (own >= 0) {
      var i = point(car)
      while (net.along(i + 1) < along(car)) i += 1
      point(car) = i
      val metres = net.along(i + 1) - net.along(i)
      val share = (along(car) - net.along(i)) / metres
      x(car) = mix(net.x(i), net.x(i + 1), share)
      y(car) = mix(net.y(i), net.y(i + 1), share)
      z(car) = mix(net.z(i), net.z(i + 1), share)
      val aside = detours.aside(car)
      if (aside != 0) {
        x(car) -= (net.z(i + 1) - net.z(i)) / metres * aside
        z(car) += (net.x(i + 1) - net.x(i)) / metres * aside
      }
      slope(car) += ((net.y(i + 1) - net.y(i)) / metres - slope(car)) * (1 - Math.exp(-speed(car) * dt / base(car)))
      val (backX, backZ) = (rearX(car) - x(car), rearZ(car) - z(car))
      val far = base(car) / Math.max(Math.sqrt(backX * backX + backZ * backZ), 1e-6)
      rearX(car) = x(car) + backX * far
      rearZ(car) = z(car) + backZ * far
    }
  }

  /** chooses what is missing of its route */
  private def plan(car: Int): Unit = {
    var before = way(car)
    var i = car * planned
    while (i < (car + 1) * planned && before >= 0) {
      if (route(i) < 0) route(i) = if (net.isTurn(before)) net.next(net.nextFirst(before)) else chooseAfter(before)
      before = route(i)
      i += 1
    }
  }

  /** @return -1 where the net ends */
  private def chooseAfter(lane: Int): Int = {
    val (from, to) = (net.nextFirst(lane), net.nextFirst(lane + 1))
    if (from == to) -1 else {
      var sum = 0.0
      var i = from
      while (i < to) {
        sum += net.choice(net.next(i))
        i += 1
      }
      var left = nextRandom() * sum
      i = from
      while (i < to - 1 && left >= net.choice(net.next(i))) {
        left -= net.choice(net.next(i))
        i += 1
      }
      net.next(i)
    }
  }

  private def nextRandom(): Double = {
    random ^= random << 13
    random ^= random >>> 7
    random ^= random << 17
    (random >>> 11) * 1.1102230246251565e-16
  }
}


private[traffic] object Traffic {
  /** ways that a car knows ahead: as many turns as it may hold, with their lanes */
  private inline val planned = 2 * Crossings.most
  /** seconds that one waits for who is in the way, but on another lane */
  private inline val patience = 6.0

  /** m/s² of who follows another, by the "intelligent driver" of Treiber, Hennecke and Helbing */
  inline def behindOf(own: Double, others: Double, gap: Double): Double = {
    val wanted = 1.6 + Math.max(0, own * 1.1 + own * (own - others) / 3.7)
    val share = wanted / Math.max(gap, 0.1)
    1.9 * (1 - share * share)
  }

  private inline def mix(from: Double, to: Double, share: Double): Double = from + (to - from) * share
}
