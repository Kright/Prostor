package me.kright.prostor.stars

import me.kright.prostor.sky.Star
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.Files
import java.nio.{ByteBuffer, ByteOrder}
import scala.collection.mutable.ArrayBuffer

class MoonGathererSuite extends AnyFunSuite {
  test("an even moon is 1 everywhere, whatever its units, and a shadow in which nothing was seen is filled from around") {
    val gatherer = new MoonGatherer(side = 32)
    for (latitude <- -89 to 89; longitude <- -180 until 180; if Math.hypot(latitude - 20, longitude + 30) > 12)
      gatherer.add(Star.towards(Math.toRadians(longitude), Math.toRadians(latitude)), 0.07)
    val map = gatherer.map().brightness
    for (row <- 0 until 32; column <- 0 until 32) assert(Math.abs(map(row, column) - 1) < 1e-6, s"$row, $column")
  }

  test("a picture of the archive is read by its label, row by row") {
    val file = Files.createTempFile("pds", ".IMG").nn
    try {
      val columns = 100
      val bytes = ByteBuffer.allocate(columns * 4 * 3).order(ByteOrder.LITTLE_ENDIAN)
      bytes.put("LABEL_RECORDS = 1\r\n  LINES   = 2\r\n LINE_SAMPLES = 100\r\nSAMPLE_TYPE = PC_REAL\r\nMAP_SCALE = 200.5 <METERS/PIXEL>\r\n".getBytes("US-ASCII"))
      for (i <- 0 until 2 * columns) bytes.putFloat((columns + i) * 4, i.toFloat)
      Files.write(file, bytes.array())

      val image = new PdsImage(file)
      val found = ArrayBuffer[Float]()
      image.foreachRow((_, values) => found ++= values)
      assert(image.number("MAP_SCALE") == 200.5)
      assert(found == ArrayBuffer.tabulate(200)(_.toFloat))
    } finally Files.delete(file)
  }
}
