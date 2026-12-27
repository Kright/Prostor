package me.kright.prostor.smoke

import me.kright.gametools.pga3d.{Pga3dMotor, Pga3dPoint, Pga3dTranslator, Pga3dVector}

import scala.collection.immutable.ArraySeq

class SmokeMotionSuite extends SmokeMotionTests {
  private val still = Pga3dVector.zero

  private def drifted(cuts: Seq[Double], mostPuffs: Int = 4096): SmokeMotion = {
    val motion = new SmokeMotion(mostPuffs)
    val drift = new TestDrift(motion)
    cuts.foreach(drift.advance)
    // off the moment of a step and of a birth
    drift.advance(0.003)
    motion
  }

  /** the distances between the same puffs of two runs, which are nearly all there in both, the least first */
  private def distances(a: SmokeMotion, b: SmokeMotion): ArraySeq[Double] = {
    val first = puffsOf(a)
    val second = puffsOf(b).map(puff => puff.detail -> puff).toMap
    val both = first.filter(puff => second.contains(puff.detail))
    assert(both.size > 100 && both.size >= 0.85 * first.size && both.size >= 0.85 * second.size)
    assert(Math.abs(amountOf(a) / amountOf(b) - 1) < 0.01)
    both.map(puff => (puff.center - second(puff.detail).center).norm).sorted
  }

  /** m² of smoke in a metre of x there */
  private def amountAcross(puffs: ArraySeq[Puff], x: Double): Double = puffs.map { puff =>
    val inside = 1 - Math.pow((x - puff.center.x) / puff.radius, 2)
    if (inside > 0) puff.amount / puff.radius * 35 / 32 * inside * inside * inside else 0
  }.sum

  private def requireSame(found: ArraySeq[Puff], expected: ArraySeq[Puff]): Unit = {
    assert(found.size == expected.size && found.nonEmpty)
    for ((one, other) <- found.zip(expected)) assert(one == other)
  }

  test("puffs give themselves to their neighbours: they grow fewer and nothing is lost") {
    val motion = new SmokeMotion(4096)
    val source = motion.source(lasting)
    for (_ <- 0 until 300) {
      source.emit(Pga3dPoint(0, 0.05, 0), Pga3dVector(0, 0.5, -3), amount = 45)
      motion.advance(1.0 / 60)
    }
    assert(motion.size < 200)
    val whole = amountOf(motion)
    assert(Math.abs(whole / (45 * 5) - 1) < 0.05, whole)
    val before = motion.size
    for (i <- 0 until 600) {
      motion.advance(1.0 / 60)
      assert(Math.abs(amountOf(motion) / whole - 1) < 0.005, s"after $i")
    }
    assert(motion.size < 0.5 * before, s"${motion.size} of $before")
  }

  test("by its life a kind keeps 37 % of its amount") {
    val motion = new SmokeMotion(4096)
    val source = motion.source(SmokeKind.tyre.copy(life = 2))
    source.emit(Pga3dPoint(0, 1, 0), still, amount = 45)
    motion.advance(0.1)
    val whole = amountOf(motion)
    motion.advance(1.95)
    assert(Math.abs(amountOf(motion) / whole - Math.exp(-1)) < 0.03)
  }

  test("a drift for 20 s is a few hundred puffs, none of them under the ground or in the car") {
    val motion = new SmokeMotion(4096)
    val drift = new TestDrift(motion)
    motion.air.ground = (x, _) => 0.05 * Math.min(x, 0)
    var deepest = 0.0
    for (_ <- 0 until 20 * 60) {
      drift.advance(1.0 / 60)
      for (puff <- puffsOf(motion)) {
        assert(puff.center.y > 0.05 * Math.min(puff.center.x, 0))
        val inCar = drift.pose.reverseSandwich(puff.center).toPointUnsafe
        val toSides = Seq(inCar - TestDrift.box.min, TestDrift.box.max - inCar).flatMap(way => Seq(way.x, way.y, way.z))
        deepest = Math.max(deepest, toSides.min)
      }
    }
    // the car turns while a puff goes straight for the 30th of a second between two steps
    assert(deepest < 0.15)
    assert(motion.size > 200 && motion.size < 900, motion.size)
    info(s"${motion.size} puffs of two tyres, the deepest in the car ${deepest} m")
  }

  test("60, 120, 144 frames a second, uneven ones and a pause between are the same smoke") {
    val even = drifted(Seq.fill(6 * 60)(1.0 / 60))
    val random = new scala.util.Random(3)
    val uneven = Iterator.continually(random.between(0.001, 0.1)).take(1000).scanLeft((0.0, 0.0)) { case ((sum, _), next) =>
      val end = Math.min(sum + next, 6)
      (end, end - sum)
    }.map(_._2).filter(_ > 1e-9).toSeq
    // the way between two calls is straight and the car goes round: the first metres are not quite the same, and turbulence makes that more
    for ((name, cuts) <- Seq(("120", Seq.fill(6 * 120)(1.0 / 120)), ("144", Seq.fill(6 * 144)(1.0 / 144)), ("uneven", uneven))) {
      val apart = distances(even, drifted(cuts))
      info(s"$name: half of the puffs within ${apart(apart.size / 2)} m, nine of ten within ${apart(apart.size * 9 / 10)} m")
      assert(apart(apart.size / 2) < 0.1 && apart(apart.size * 9 / 10) < 0.5)
    }
    assert(distances(even, drifted(Seq.fill(3 * 60)(1.0 / 60) ++ Seq.fill(100)(0.0) ++ Seq.fill(3 * 60)(1.0 / 60))).last < 1e-9)
  }

  test("on a straight way 30, 120 and 1000 calls a second are the same smoke to the micrometre") {
    def after(perSecond: Int): SmokeMotion = {
      val motion = new SmokeMotion(4096)
      val body = motion.body(TestDrift.box)
      val source = motion.source(SmokeKind.tyre)
      val velocity = Pga3dVector(3, 0, 11)
      for (i <- 0 to 4 * perSecond) {
        val at = Pga3dPoint(0, 0, 0) + velocity * (i.toDouble / perSecond)
        body.move(Pga3dTranslator.addVector(at - Pga3dPoint(0, 0, 0)).toMotor, velocity)
        source.emit(at + Pga3dVector(0.7, 0.05, -1.5), Pga3dVector(0, 1, 3), amount = 45)
        motion.advance(if (i == 0) 0 else 1.0 / perSecond)
      }
      motion.advance(0.003)
      motion
    }
    val usual = after(60)
    for (perSecond <- Seq(30, 120, 1000)) assert(distances(usual, after(perSecond)).last < 1e-6, perSecond)
  }

  test("the same calls are the same smoke bit for bit, after a reset too") {
    val cuts = Seq.tabulate(300)(i => if (i % 3 == 0) 1.0 / 60 else 1.0 / 90)
    val first = drifted(cuts)
    requireSame(puffsOf(first), puffsOf(drifted(cuts)))

    val motion = new SmokeMotion(4096)
    val source = motion.source(SmokeKind.tyre)
    def run(): ArraySeq[Puff] = {
      for (i <- 0 until 200) {
        source.emit(Pga3dPoint(0.1 * i, 0.1, 0), Pga3dVector(0, 1, 0), amount = 20)
        motion.advance(1.0 / 60)
      }
      puffsOf(motion)
    }
    val before = run()
    motion.reset()
    assert(motion.size == 0 && motion.time == 0)
    requireSame(run(), before)
  }

  test("nothing jumps: from one moment to the next a puff moves, widens and gives by its speeds alone, through steps and merging") {
    val motion = new SmokeMotion(4096)
    val drift = new TestDrift(motion, withBody = false)
    for (_ <- 0 until 3 * 60) drift.advance(1.0 / 60)
    val pause = 1.0 / 960
    var before = puffsOf(motion)
    for (_ <- 0 until 960) {
      motion.advance(pause)
      val now = puffsOf(motion)
      // those that are gone are found by what is theirs for good
      val byDetail = before.map(puff => puff.detail -> puff).toMap
      for (puff <- now) {
        val same = byDetail(puff.detail)
        assert((puff.center - same.center).norm < 12 * pause)
        assert(Math.abs(puff.radius - same.radius) < 3 * pause)
        assert(Math.abs(puff.amount - same.amount) < 6 * pause)
        assert((puff.rotor - same.rotor).norm < 8 * pause)
      }
      val left = now.map(_.detail).toSet
      for (gone <- before if !left(gone.detail)) assert(gone.depth < 0.01, gone)
      before = now
    }
  }

  test("at 60 m/s the trail is no string of beads, at the birth of it and later") {
    val motion = new SmokeMotion(4096)
    val source = motion.source(lasting)
    for (i <- 0 to 60) {
      source.emit(Pga3dPoint(i, 0.1, 0), still, amount = 45)
      motion.advance(1.0 / 60)
    }
    val puffs = puffsOf(motion)
    val along = ArraySeq.tabulate(550)(i => amountAcross(puffs, 59 - 0.1 * i))
    val mean = along.sum / along.size
    info(s"at the birth ${along.take(50).min / mean} of the mean, later ${along.drop(50).min / mean}")
    assert(along.take(50).min > 0.03 * mean && along.drop(50).min > 0.25 * mean)
  }

  test("a thin trail at 100 m/s stays a line with little turbulence, and becomes lumps with that of open air") {
    def unevenness(kind: SmokeKind): Double = {
      val puffs = puffsOf(TestTrail.motion(kind))
      val along = ArraySeq.tabulate(1600)(i => amountAcross(puffs, TestTrail.behind(100 + 0.5 * i).x) * Math.exp((100 + 0.5 * i) / 100 / kind.life))
      val mean = along.sum / along.size
      Math.sqrt(along.map(amount => (amount / mean - 1) * (amount / mean - 1)).sum / along.size)
    }

    val calm = unevenness(TestTrail.kind)
    val open = unevenness(TestTrail.kind.copy(turbulence = 1))
    info(s"$calm of the mean, $open with all of the turbulence")
    assert(calm < 0.4 && open > 0.6)
  }

  test("a puff is born at its source at any moment between two steps, and leaves it with the velocity it is given") {
    val motion = new SmokeMotion(4096)
    val source = motion.source(SmokeKind.tyre)
    for (_ <- 0 until 480) {
      source.emit(Pga3dPoint(0, 1, 0), Pga3dVector(0, 0, -30), amount = 45)
      motion.advance(1.0 / 480)
      for (puff <- puffsOf(motion) if puff.age < 0.02) assert(Math.abs(puff.center.z + 30 * puff.age) < 0.6 && puff.center.z < 0.4, puff.age)
    }
  }

  test("a source goes evenly from call to call; an advance without a call has none of it, and the next line begins anew") {
    val motion = new SmokeMotion(4096)
    val source = motion.source(SmokeKind.tyre)
    source.emit(Pga3dPoint(0, 1, 0), still, amount = 0)
    motion.advance(0.5)
    assert(motion.size == 0)
    source.emit(Pga3dPoint(10, 1, 0), still, amount = 45)
    motion.advance(0.01)
    assert(puffsOf(motion).nonEmpty && puffsOf(motion).forall(puff => puff.center.x > -1 && puff.center.x < 11))
    val between = puffsOf(motion).map(_.center.x)
    assert(between.min < 1 && between.max > 9)

    val before = motion.size
    motion.advance(0.01)
    source.emit(Pga3dPoint(100, 1, 0), still, amount = 45)
    motion.advance(0.05)
    assert(motion.size > before && puffsOf(motion).drop(before).forall(_.center.x > 98))
  }

  test("there are never more than `mostPuffs`; what a source gives is there all the same") {
    def after(most: Int): SmokeMotion = {
      val motion = new SmokeMotion(most)
      val sources = ArraySeq.fill(6)(motion.source(lasting))
      for (i <- 0 until 10 * 60) {
        for ((source, k) <- sources.zipWithIndex) source.emit(Pga3dPoint(3 * k, 0.1, 0.1 * i), still, amount = 45)
        motion.advance(1.0 / 60)
        assert(motion.size <= most)
      }
      motion
    }
    val (free, few) = (after(4096), after(600))
    assert(few.size < 0.8 * free.size, s"${few.size}, ${free.size}")
    assert(Math.abs(amountOf(few) / amountOf(free) - 1) < 0.05, s"${amountOf(few)}, ${amountOf(free)}")
  }

  test("a body that drives through smoke takes some of it along; one that is closed is gone") {
    def after(withBody: Boolean): SmokeMotion = {
      val motion = new SmokeMotion(4096)
      motion.air.wind = still
      val source = motion.source(lasting)
      for (i <- 0 until 60) {
        source.emit(Pga3dPoint(0.1 * i - 3, 0.5, 0), still, amount = 45)
        motion.advance(1.0 / 60)
      }
      val body = motion.body(TestDrift.box)
      for (i <- 0 until 60) {
        if (withBody) body.move(Pga3dTranslator.addVector(Pga3dVector(0, 0, 0.5 * i - 15)).toMotor, Pga3dVector(0, 0, 30))
        motion.advance(1.0 / 60)
      }
      body.close()
      motion.advance(0)
      assert(motion.air.bodies.isEmpty)
      motion
    }
    def ahead(motion: SmokeMotion): Double = puffsOf(motion).map(_.center.z).max
    assert(ahead(after(withBody = true)) > ahead(after(withBody = false)) + 0.5, s"${ahead(after(withBody = true))}")
  }

  test("a body that is closed is not felt from the next advance on, however long that is") {
    def after(withBody: Boolean): SmokeMotion = {
      val motion = new SmokeMotion(4096)
      motion.air.wind = still
      val source = motion.source(lasting)
      val body = motion.body(TestDrift.box)
      if (withBody) body.move(Pga3dTranslator.addVector(Pga3dVector(0, 0, -20)).toMotor, Pga3dVector(0, 0, 40))
      for (_ <- 0 until 30) {
        source.emit(Pga3dPoint(0, 0.5, 0), still, amount = 45)
        motion.advance(1.0 / 60)
      }
      if (withBody) body.move(Pga3dMotor.id, Pga3dVector(0, 0, 40))
      body.close()
      motion.advance(0.5)
      motion
    }
    requireSame(puffsOf(after(withBody = true)), puffsOf(after(withBody = false)))
  }

  test("a closed source gives no more and what it gave lives on until it is seen no more") {
    val motion = new SmokeMotion(4096)
    val source = motion.source(SmokeKind.tyre.copy(life = 1))
    for (_ <- 0 until 30) {
      source.emit(Pga3dPoint(0, 1, 0), still, amount = 45)
      motion.advance(1.0 / 60)
    }
    source.close()
    source.emit(Pga3dPoint(0, 1, 0), still, amount = 45)
    val before = motion.size
    motion.advance(1.0 / 60)
    assert(motion.size == before && motion.sources.nonEmpty)
    motion.advance(20)
    assert(motion.size == 0)
    assert(motion.sources.isEmpty)
  }

  test("what is no amount and no time is refused with its number") {
    val motion = new SmokeMotion(4096)
    val source = motion.source(SmokeKind.tyre)
    for (wrong <- Seq(-1.0, Double.NaN, Double.PositiveInfinity)) {
      assert(intercept[IllegalArgumentException](source.emit(Pga3dPoint(0, 0, 0), still, wrong)).getMessage.nn.contains(wrong.toString))
      assert(intercept[IllegalArgumentException](motion.advance(wrong)).getMessage.nn.contains(wrong.toString))
    }
  }
}
