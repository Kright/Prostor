package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.acoustics.Built.*
import org.scalatest.funsuite.AnyFunSuite

/** What a single run of the rays finds, for each is heard as it is for 150 ms. Near walls are left to the rays too. */
class EchoRunsSuite extends AnyFunSuite {
  /** the energy of the first so many parts of a response, over that of the sound a metre away */
  private def energy(rays: PhononSimulator, listener: Pga3dPoint, source: Pga3dPoint, parts: Int): Double = {
    for (i <- rays.params.indices) rays.place(i, isUsed = i == 0, source.x, source.y, source.z)
    rays.run(listener.x, listener.y, listener.z, areMirrored = false)
    (0 until Math.min(parts, rays.times)).map(rays.energy(0, _, 0)).sum
  }

  /** the seat of an open car, 1 m over the road, and one of its sounds, 1.3 to 2.4 m behind it */
  private def seats(count: Int): Seq[(listener: Pga3dPoint, source: Pga3dPoint)] = {
    val random = new java.util.Random(5)
    def between(from: Double, to: Double) = from + (to - from) * random.nextDouble()
    Seq.fill(count) {
      val (x, z) = (between(-0.5, 0.5), between(-50, 50))
      (listener = Pga3dPoint(x, 0, z), source = Pga3dPoint(x + between(-0.3, 0.3), between(-0.7, -0.2), z - between(1.3, 2.2)))
    }
  }

  for (quality <- AcousticQuality.values; (name, bottom) <- Seq("guard rails" -> -0.7, "low walls" -> -1.0)) test(s"$quality: between $name nearly as smooth as mirrors one run of a thousand at most is 3 dB off the median") {
    val smooth = absorbing(0.02, 0.05)
    val sides = for (side <- Seq(-1, 1)) yield box("side", smooth, Pga3dPoint(side * 5.05 - 0.05, bottom, -300), Pga3dPoint(side * 5.05 + 0.05, -0.2, 300))
    val runs = withRays(quality, ground(smooth, y = -1) +: sides)(rays => seats(3000).map(seat => energy(rays, seat.listener, seat.source, rays.times))).sorted
    val off = runs.map(run => db(run / runs(runs.size / 2)))
    info(f"${off.head}%.1f to ${off.last}%.1f dB of the median, all but a thousandth to ${off(runs.size - 4)}%.1f")
    assert(off.count(Math.abs(_) > 3) <= 3 && off.last < 6)
  }

  for (quality <- AcousticQuality.values) test(s"$quality: between two mirrors on a road that is one each run finds what the images by hand say") {
    val taken = 0.03
    val mirror = absorbing(taken, 0)
    val sides = for (side <- Seq(-1, 1)) yield box("side", mirror, Pga3dPoint(side * 5.5 - 0.5, -2, -300), Pga3dPoint(side * 5.5 + 0.5, 300, 300))

    /** of the first tenth of a second, without what comes within 10 ms */
    def byHand(listener: Pga3dPoint, source: Pga3dPoint): Double = {
      val images = for (n <- -10 to 10; road <- 0 to 1 if n != 0 || road != 0) yield {
        val image = Pga3dPoint(10 * n + (if (n % 2 == 0) source.x else -source.x), if (road == 0) source.y else -2 - source.y, source.z)
        val metres = (image - listener).norm
        val late = (metres - (source - listener).norm) / PhononSimulator.speed
        if (late < 0.01 || late > 0.1) 0.0 else Math.pow(1 - taken, Math.abs(n) + road) / (metres * metres)
      }
      images.sum
    }

    val off = withRays(quality, ground(mirror, y = -1) +: sides)(rays => seats(1000).map(seat => db(energy(rays, seat.listener, seat.source, parts = 2) / byHand(seat.listener, seat.source)))).sorted
    info(f"${off.head}%.1f to ${off.last}%.1f dB, the middle one ${off(off.size / 2)}%.1f")
    assert(off.head > -3 && off.last < 1)
  }
}
