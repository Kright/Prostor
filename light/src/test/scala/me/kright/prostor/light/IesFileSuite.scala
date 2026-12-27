package me.kright.prostor.light

import me.kright.gametools.pga3d.Pga3dVector
import org.scalactic.Tolerance
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.Files

class IesFileSuite extends AnyFunSuite, Tolerance {
  /** @param around degrees, against the clock as seen from above the lamp, whose axis is down */
  private def direction(down: Double, around: Double): Pga3dVector = {
    val (v, h) = (Math.toRadians(down), Math.toRadians(around))
    Pga3dVector(Math.sin(v) * Math.cos(h), -Math.sin(v) * Math.sin(h), Math.cos(v))
  }

  private def file(horizontals: String, values: String, header: String = "IESNA:LM-63-2002", tilt: String = "TILT=NONE",
                   multiplier: Double = 1, kind: Int = 1, factors: String = "1 1"): IesFile = {
    val count = horizontals.trim.split(" ").length
    IesFile.read(s"$header\r\n[TEST] none, 1 2 3\r\n$tilt\r\n1 1000 $multiplier 3 $count $kind 2 0.1,0.2 0\r\n$factors 100\r\n0 45\r\n90\r\n$horizontals\r\n$values\r\n", "test.ies")
  }

  test("candela are found between the angles of the file, and none past them") {
    val lamp = file("0", "100 60 0", multiplier = 2, factors = "0.5 0.5")
    assert(lamp.candela(direction(0, 0)) == 50)
    assert(lamp.candela(direction(22.5, 200)) === 40.0 +- 1e-9)
    assert(lamp.candela(direction(45, 77)) === 30.0 +- 1e-9)
    assert(lamp.candela(direction(100, 0)) == 0)
  }

  test("since 2019 the second factor is no factor") {
    assert(file("0", "100 60 0", header = "IES:LM-63-2019", factors = "0.5 1.10000").candela(direction(0, 0)) == 50)
  }

  test("a quarter, a half and all of the angles around, and a half across; a lamp shines along the plane of 90 degrees towards its -y") {
    val quarter = file("0 90", "1 10 0 1 20 0")
    for ((around, expected) <- Seq(0 -> 10, 45 -> 15, 90 -> 20, 135 -> 15, 180 -> 10, 225 -> 15, 270 -> 20, 315 -> 15)) {
      assert(quarter.candela(direction(45, around)) === expected.toDouble +- 1e-9, s"at $around")
    }
    val half = file("0 90 180", "1 10 0 1 20 0 1 30 0")
    for ((around, expected) <- Seq(0 -> 10, 45 -> 15, 90 -> 20, 180 -> 30, 225 -> 25, 270 -> 20)) {
      assert(half.candela(direction(45, around)) === expected.toDouble +- 1e-9, s"at $around")
    }
    val across = file("90 180 270", "1 10 0 1 20 0 1 30 0")
    for ((around, expected) <- Seq(0 -> 20, 45 -> 15, 90 -> 10, 180 -> 20, 270 -> 30, 315 -> 25)) {
      assert(across.candela(direction(45, around)) === expected.toDouble +- 1e-9, s"at $around")
    }
    val all = file("0 90 180 270 360", "1 10 0 1 20 0 1 30 0 1 40 0 1 10 0")
    for ((around, expected) <- Seq(0 -> 10, 90 -> 20, 180 -> 30, 270 -> 40, 315 -> 25)) {
      assert(all.candela(direction(45, around)) === expected.toDouble +- 1e-9, s"at $around")
    }
    assert(all.candela(Pga3dVector(0, -1, 1).normalizedByNorm) === 20.0 +- 1e-9)
  }

  test("the tilts of a file are passed over") {
    assert(file("0", "100 60 0", tilt = "TILT=INCLUDE\r\n1\r\n2\r\n0 90\r\n1.0 0.9").candela(direction(0, 0)) == 100)
  }

  test("what cannot be read is refused with the name of the file") {
    def refused(read: => Any, words: String): Unit = {
      val message = intercept[IllegalArgumentException](read).getMessage.nn
      assert(message.contains("test.ies") && message.contains(words), message)
    }

    refused(IesFile.read("hello", "test.ies"), "TILT")
    refused(file("0", "100 60"), "nothing where the candela")
    refused(file("0", "100 sixty 0"), "sixty where the candela")
    refused(file("0", "100 60 0", kind = 3), "type A")
    refused(file("90 0", "1 1 1 1 1 1"), "horizontal angles do not grow")
  }

  test("a beam from a file has the brightest candela of the file") {
    val path = Files.createTempFile("lamp", ".ies")
    try {
      Files.writeString(path, "IESNA91\nTILT=NONE\n1 1000 1 3 1 1 2 0 0 0\n1 1 100\n0 45 90\n0\n100 60 0\n")
      assert(Beam.ofIes(path).candela === 100.0 +- 1e-6)
    } finally Files.delete(path)
  }
}
