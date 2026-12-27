package me.kright.prostor.view

import me.kright.gametools.pga3d.{Pga3dPoint, Pga3dRotor, Pga3dVector}
import me.kright.prostor.view.GpuPlaces.*
import me.kright.prostor.vulkan.struct.{GpuStruct, IVec3, Pad}

import scala.collection.immutable.ArraySeq
import scala.util.Random

final case class PlaceSeen(metres: IVec3, pad0: Pad[4], inside: Pga3dVector, pad1: Pad[4], origin: IVec3, pad2: Pad[4]) derives GpuStruct

final case class Turn(rotor: Pga3dRotor, vector: Pga3dVector, pad: Pad[4]) derives GpuStruct

class GpuPlacesSuite extends GlslDeviceSuite {
  private val farthest = 2e9

  private def uniform(random: Random, limit: Double): Double = random.between(-limit, limit)

  private def around(random: Random, center: Pga3dPoint, limit: Double): Pga3dPoint = {
    center + Pga3dVector(uniform(random, limit), uniform(random, limit), uniform(random, limit))
  }

  test("whole metres are counted downwards, so the rest is from 0 to 1 for negative places too, and zero for whole ones") {
    val place = Pga3dPoint(-0.25, 3, -7)
    assert(place.wholeMetres == IVec3(-1, 3, -7))
    assert(place.insideMetre == Pga3dVector(0.75, 0, 0))
    assert(Pga3dPoint(-1e-300, 2e9 + 0.5, -2e9).wholeMetres == IVec3(-1, 2_000_000_000, -2_000_000_000))
    assert(Pga3dPoint(-1e-300, 2e9 + 0.5, -2e9).insideMetre == Pga3dVector(1, 0.5, 0))
  }

  test("whole metres and the rest give the place back to the last bit of a double, up to 2e9 m") {
    val random = new Random(1)
    for (limit <- ArraySeq(1.0, 1e3, 1e6, farthest); _ <- 0 until 10_000) {
      val place = around(random, Pga3dPoint(0, 0, 0), limit)
      val metres = place.wholeMetres
      val back = Pga3dPoint(metres.x, metres.y, metres.z) + place.insideMetre
      assert((back - place).norm <= 2e-16 * Math.max(1, limit), s"$place")
    }
  }

  deviceTest("nearOrigin errs by less than a step of a float at that distance: around origins up to 2e9 m, across zero, for whole places") {
    val random = new Random(2)
    val origins = ArraySeq(Pga3dPoint(0, 0, 0), Pga3dPoint(-1, 1, 0), Pga3dPoint(100_000, -3, -100_000), Pga3dPoint(farthest, -farthest, farthest - 1))
    for (distance <- ArraySeq(1.0, 1e3, 1e5)) {
      val seen = ArraySeq.tabulate(40_000) { i =>
        val origin = origins(i % origins.size)
        val place = around(random, origin, distance)
        (origin, if (i % 5 == 0) Pga3dPoint(Math.rint(place.x), Math.rint(place.y), Math.rint(place.z)) else place)
      }
      val inputs = seen.map((origin, place) => PlaceSeen(place.wholeMetres, Pad(), place.insideMetre, Pad(), origin.wholeMetres, Pad()))
      val found = answers(inputs, "vec4(nearOrigin(from.metres, from.inside, from.origin), 0.0)", ViewGlsl.places)
      val errors = seen.zip(found).map { case ((origin, place), answer) =>
        val expected = place - origin
        val error = answer.xyz - expected
        Math.max(Math.abs(error.x), Math.max(Math.abs(error.y), Math.abs(error.z)))
      }
      info(s"within $distance m: ${errors.max} m")
      assert(errors.max <= Math.ulp(distance.toFloat))
    }
  }

  deviceTest("turned is the sandwich of a rotor, of quarter and half turns too") {
    val random = new Random(3)
    val h = Math.sqrt(0.5)
    val special = ArraySeq(Pga3dRotor(1, 0, 0, 0), Pga3dRotor(-1, 0, 0, 0), Pga3dRotor(0, 1, 0, 0), Pga3dRotor(0, 0, 1, 0), Pga3dRotor(0, 0, 0, 1),
      Pga3dRotor(h, h, 0, 0), Pga3dRotor(h, 0, -h, 0), Pga3dRotor(h, 0, 0, h))
    val turns = ArraySeq.tabulate(20_000) { i =>
      val rotor = if (i < 80) special(i % special.size)
        else Pga3dRotor(random.nextGaussian(), random.nextGaussian(), random.nextGaussian(), random.nextGaussian()).normalizedByNorm
      Turn(rotor, Pga3dVector(uniform(random, 100), uniform(random, 100), uniform(random, 100)), Pad())
    }
    val found = answers(turns, "vec4(turned(from.rotor, from.vector), 0.0)", ViewGlsl.places)
    val errors = turns.zip(found).map((turn, answer) => (answer.xyz - turn.rotor.sandwich(turn.vector)).norm / turn.vector.norm)
    info(s"the largest error is ${errors.max} of the length")
    assert(errors.max < 6e-7)
  }
}
