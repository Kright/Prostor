package me.kright.prostor.voices

import me.kright.prostor.sound.Resonator

import scala.collection.immutable.ArraySeq

/** All that rings in one body, side by side. */
private[voices] final class Rings(sounds: ArraySeq[RingSound]) {
  private val bodies = sounds.map(ring => new Resonator(ring.hertz, ring.octaves)).toArray
  private val shares = sounds.map(_.share).toArray

  def next(knock: Double): Double = {
    var sum = 0.0
    var k = 0
    while (k < bodies.length) {
      sum += shares(k) * bodies(k).next(knock)
      k += 1
    }
    sum
  }
}
