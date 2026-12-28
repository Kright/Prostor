package me.kright.prostor.acoustics

import me.kright.gametools.pga3d.Pga3dPoint
import me.kright.prostor.acoustics.Built.*
import me.kright.prostor.model.Placement
import me.kright.prostor.sound.{SoundBlock, SpaceBlock}
import org.scalatest.funsuite.AnyFunSuite

import scala.util.Using

/** What the rays tell of a place, and what the network makes of it. */
class EnclosureSuite extends AnyFunSuite {
  /** after some runs at a place */
  private def told(quality: AcousticQuality, meshes: Seq[AcousticMesh], yaw: Double = 0): (tail: Array[Double], room: Array[Double]) = Using.resource(new PhononContext) { context =>
    Using.resource(new Walls(context)) { walls =>
      meshes.foreach(walls.add(_, Placement.at(0, 0, 0, yaw = yaw)))
      walls.applyChanges()
      Using.resource(new PhononSimulator(context, walls, quality)) { simulator =>
        val enclosure = new Enclosure(simulator, quality.places)
        for (run <- 0 until 20) {
          for (i <- 0 until quality.places) simulator.place(i, isUsed = i == 0, 2, 0, 1)
          simulator.run(run * 1e-3, 0, 0)
          enclosure.look(run * 1e-3, 0, 0, isElsewhere = run == 0, isUsed = Array.tabulate(quality.places)(_ == 0), isNew = Array.fill(quality.places)(run == 0))
        }
        val (tail, room) = (new Array[Double](Enclosure.tailNumbers(quality.places)), new Array[Double](Hum.numbers))
        assert(enclosure.tail.read(tail) && enclosure.room.read(room))
        (tail = tail, room = room)
      }
    }
  }

  for (quality <- AcousticQuality.values) test(s"$quality: a room and a tunnel are known by their sizes, however they are turned, and how fast they lose a sound") {
    for (yaw <- Seq(0.0, 0.4)) {
      val share = 0.1
      val (x, y, z) = (12.0, 5.0, 8.0)
      val room = told(quality, Seq(box("room", absorbing(share, 0.3), Pga3dPoint(-5, -2, -4), Pga3dPoint(x - 5, y - 2, z - 4))), yaw)
      val sizes = Seq(room.room(Hum.length), room.room(Hum.width)).sorted :+ room.room(Hum.height)
      val eyring = -PhononSimulator.speed * 2 * (x * y + x * z + y * z) * Math.log(1 - share) / (4 * x * y * z)
      val rate = room.tail(Enclosure.rates) - PhononSimulator.airRates(0)
      info(f"a room of $z%.0f, $x%.0f, $y%.0f m: ${sizes.map(one => f"$one%.1f").mkString(", ")}; $rate%.1f a second, by Eyring $eyring%.1f")
      for ((found, size) <- sizes.zip(Seq(z, x, y))) assert(Math.abs(found / size - 1) < 0.15)
      assert(room.room(Hum.closure) > 0.95 && Math.abs(rate / eyring - 1) < 0.15)

      val tunnel = told(quality, Built.tunnel(width = 10, height = 6, length = 300), yaw)
      val across = Math.min(tunnel.room(Hum.length), tunnel.room(Hum.width))
      info(f"a tunnel 10 m wide and 6 high: $across%.1f, ${tunnel.room(Hum.height)}%.1f; closed ${tunnel.room(Hum.closure)}%.2f")
      assert(Math.abs(across / 10 - 1) < 0.15 && Math.abs(tunnel.room(Hum.height) / 6 - 1) < 0.15 && tunnel.room(Hum.closure) > 0.8)
    }
  }

  test("a field and a street are not closed") {
    val field = Seq(Built.ground(AcousticMaterial.asphalt, y = -1.7))
    val street = field ++ (for (side <- Seq(-1, 1)) yield box("houses", AcousticMaterial.brick, Pga3dPoint(side * 12 - 4, -2, -150), Pga3dPoint(side * 12 + 4, 10, 150)))
    for (quality <- AcousticQuality.values; place <- Seq(field, street)) assert(told(quality, place).room(Hum.closure) < 0.02)
  }

  test("the network rings as loud and as long as it is told, and as much from each direction") {
    val place = new EchoPlace
    place.begin()
    val answers = Array.fill(PhononEcho.directions)(new SpaceBlock)
    val samples = SoundBlock.rate
    val tail = new EchoTail(Array(place), samples)
    val told = new Array[Double](Enclosure.tailNumbers(1))
    val rate = 5.0
    for (band <- 0 until PhononSimulator.bands) {
      told(Enclosure.rates + band) = rate
      told(Enclosure.gains + band) = Math.sqrt(1 / EchoTail.power)
      told(Enclosure.shares + band) = 1
    }
    val random = new java.util.Random(1)
    val blocks = 4 * SoundBlock.rate / SoundBlock.frames
    val energies = Array.tabulate(blocks) { block =>
      // of the energy 1 in all, in the first block
      for (i <- place.input.indices) place.input(i) = if (block == 0) (random.nextGaussian() / Math.sqrt(SoundBlock.frames)).toFloat else 0
      answers.foreach(answer => java.util.Arrays.fill(answer.samples, 0f))
      tail.follow(told)
      tail.addTo(answers, isKnown = true)
      answers.map(_.samples.map(sample => sample.toDouble * sample).sum)
    }

    def of(from: Double, to: Double) = energies.slice((from / SoundBlock.seconds).toInt, (to / SoundBlock.seconds).toInt)
    val begins = (samples - EchoTail.crossfade).toDouble / SoundBlock.rate
    assert(of(0, begins - 0.01).flatten.sum == 0)
    val end = 1 + EchoTail.lateness
    for (from <- Seq(end + 0.1, end + 0.5, end + 1, end + 2)) {
      val found = of(from, from + 0.4)
      val expected = (Math.exp(-rate * (from - end)) - Math.exp(-rate * (from + 0.4 - end))) / rate
      val sides = found.transpose.map(_.sum)
      info(f"from $from%.2f s: ${db(found.flatten.sum / expected)}%.1f dB off, directions ${sides.map(one => f"${db(4 * one / sides.sum)}%.1f").mkString(", ")}")
      assert(Math.abs(db(found.flatten.sum / expected)) < 1)
      for (side <- sides) assert(Math.abs(db(4 * side / sides.sum)) < 1.5)
    }
  }

  test("a delay gives back what was written, wherever it stands in its ring") {
    for (delay <- Seq(0, 1, 255, 256, 257, 1000)) {
      val line = new SoundDelay(delay)
      val (in, out) = (new Array[Float](SoundBlock.frames), new Array[Float](SoundBlock.frames))
      for (block <- 0 until 40) {
        def sampleAt(i: Int): Float = Math.max(0, block * SoundBlock.frames + i - delay + 1).toFloat
        if (delay >= SoundBlock.frames) {
          line.readAhead(delay, out)
          for (i <- out.indices) assert(out(i) == sampleAt(i))
        }
        for (i <- in.indices) in(i) = (block * SoundBlock.frames + i + 1).toFloat
        line.write(in)
        line.read(delay, out)
        for (i <- out.indices) assert(out(i) == sampleAt(i))
      }
    }
  }
}
