package me.kright.prostor.region.traffic

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.region.site.Chance

import scala.collection.immutable.ArraySeq

/** Ships and launches on the rivers and canals around the eye, where they are: each looks ahead for the widest water and keeps to it, and turns where it ends. */
final class Sailing(startWater: BoatWater, val kinds: ArraySeq[BoatKind]) {
  private var water = startWater
  private val count = kinds.length
  /** yaw: of the way of its bow from the south, over the east */
  val x, z, yaw: Array[Double] = new Array(count)
  val isThere = new Array[Boolean](count)
  /** to which side it turns if there is no way ahead: until there is one */
  private val turnsTo: Array[Double] = Array.tabulate(count)(i => if (Chance.of(i.toLong, "turns") < 0.5) -1 else 1)
  private var random = 88172645463325252L

  def moveTo(other: BoatWater): Unit = {
    water = other
    for (i <- 0 until count if isThere(i)) isThere(i) = water.room(x(i), z(i)) > 0
  }

  def present: Int = isThere.count(identity)

  def height(i: Int): Double = water.height(x(i), z(i))

  def follow(eye: Pga3dPoint, dt: Double): Unit = if (water.wide.nonEmpty) {
    var i = 0
    while (i < count) {
      if (isThere(i) && far(i, eye) > kinds(i).seenTo) isThere(i) = false
      if (isThere(i)) steer(i, dt) else begin(i, eye)
      i += 1
    }
  }

  private def far(i: Int, eye: Pga3dPoint): Double = Math.hypot(x(i) - eye.x, z(i) - eye.z)

  /** as many as there is water: a place chosen at random that is too far away stays empty in this turn */
  private def begin(i: Int, eye: Pga3dPoint): Unit = {
    val kind = kinds(i)
    var tries = 0
    while (tries < (if (hasBegun) 8 else 100) && !isThere(i)) {
      random ^= random << 13
      random ^= random >>> 7
      random ^= random << 17
      val at = water.wide(Math.floorMod(random, water.wide.length))
      val away = Math.hypot(at.x - eye.x, at.z - eye.z)
      if (away < kind.seenTo * 0.9 && (away > kind.seenTo * 0.47 || !hasBegun)) {
        val room = water.room(at.x, at.z)
        if (room > kind.room + 3 && room < kind.widest && !isNearOther(i, at.x, at.z, 2)) {
          x(i) = at.x
          z(i) = at.z
          yaw(i) = 2 * Math.PI * Math.floorMod(random >>> 20, 1000) / 1000
          isThere(i) = true
        }
      }
      tries += 1
    }
    turns += 1
    if (turns > 10 * count) hasBegun = true
  }

  /** at first they come into sight too */
  private var hasBegun = false
  private var turns = 0

  private def steer(i: Int, dt: Double): Unit = {
    val kind = kinds(i)
    var (best, wanted) = (Double.NegativeInfinity, 0.0)
    var k = -4
    while (k <= 4) {
      val off = 0.22 * k * Math.abs(k) / 2
      val worth = roomAhead(i, yaw(i) + off) - Math.abs(off) * 5
      if (worth > best) {
        best = worth
        wanted = off
      }
      k += 1
    }
    val isShut = best < kind.room * 1.5
    if (isShut) wanted = turnsTo(i)
    yaw(i) += Math.clamp(wanted, -kind.turn, kind.turn) * dt
    val speed = kind.speed * (if (isShut) 0.45 else 1)
    val (toX, toZ) = (x(i) + Math.sin(yaw(i)) * speed * dt, z(i) + Math.cos(yaw(i)) * speed * dt)
    // it never comes ashore: where it cannot turn in time it stands and turns
    if (water.room(toX + Math.sin(yaw(i)) * kind.length / 2, toZ + Math.cos(yaw(i)) * kind.length / 2) > kind.half + 0.8 + 0.2 * kind.room) {
      x(i) = toX
      z(i) = toZ
    }
  }

  private def roomAhead(i: Int, way: Double): Double = {
    val reach = kinds(i).length * 0.7 + kinds(i).room * 1.3
    var sum = 0.0
    var k = 1
    while (k <= 3) {
      val (atX, atZ) = (x(i) + Math.sin(way) * reach * k, z(i) + Math.cos(way) * reach * k)
      val room = water.room(atX, atZ)
      sum += Math.min(room, kinds(i).room * 2) - (if (room < kinds(i).room) 25 else 0) - (if (isNearOther(i, atX, atZ, 1)) 30 else 0)
      k += 1
    }
    sum
  }

  /** @param times of the metres that two of them keep apart */
  private def isNearOther(i: Int, atX: Double, atZ: Double, times: Double): Boolean = {
    var other = 0
    var isNear = false
    while (other < count && !isNear) {
      val metres = times * 0.7 * (kinds(i).length + kinds(other).length)
      isNear = other != i && isThere(other) && Math.abs(x(other) - atX) < metres && Math.abs(z(other) - atZ) < metres
      other += 1
    }
    isNear
  }
}
