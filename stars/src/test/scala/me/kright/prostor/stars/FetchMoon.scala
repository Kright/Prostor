package me.kright.prostor.stars

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.sky.Star

import java.awt.image.BufferedImage
import java.nio.file.Path
import javax.imageio.ImageIO
import scala.collection.immutable.ArraySeq

/** Makes `moon.png` anew out of the archive of the camera: `sbt "stars/Test/runMain me.kright.prostor.stars.fetchMoon"`. It takes 1.4 GB from there and keeps
 * them in `stars/target/lroc`. */
@main def fetchMoon(): Unit = {
  val side = 768
  val downloads = new Downloads(Path.of("target/lroc"))
  def fetched(product: String): Path =
    downloads.fetched(s"https://pds.lroc.im-ldi.com/data/LRO-L-LROC-5-RDR-V1.0/LROLRC_2001/DATA/MDR/WAC_EMP/WAC_EMP_566NM_$product.IMG")

  val gatherer = new MoonGatherer(side)
  for (pole <- ArraySeq(MoonPole.North, MoonPole.South)) {
    val tiles = ArraySeq("045", "135", "225", "315").map(longitude => new PdsImage(fetched(s"E300${pole.letter}${longitude}0_064P")))
    val sheet = new PdsImage(fetched(s"P900${pole.letter}0000_152P"))
    val share = pole.meanAtJoint(tiles.map(pole.placesOfTile), inTile = true) / pole.meanAtJoint(ArraySeq(pole.placesOfSheet(sheet)), inTile = false)
    println(s"the sheet of ${pole.letter} times $share")
    for (tile <- tiles) pole.placesOfTile(tile)(gatherer.add)
    pole.placesOfSheet(sheet)((place, value) => gatherer.add(place, value * share))
  }

  val map = gatherer.map().brightness
  val picture = new BufferedImage(side, side, BufferedImage.TYPE_BYTE_GRAY)
  var brightest = 0.0f
  for (row <- 0 until side; column <- 0 until side) {
    brightest = Math.max(brightest, map(row, column))
    picture.getRaster.nn.setSample(column, row, 0, Math.min(Math.round(255 * Math.sqrt(map(row, column) / MoonFace.white)), 255).toInt)
  }
  ImageIO.write(picture, "png", Path.of("src/main/resources/me/kright/prostor/stars/moon.png").toFile)
  println(s"the brightest texel is $brightest")
}

/** a function that is given each place and its value */
private type Places = ((Pga3dVector, Double) => Unit) => Unit

/** One of the halves of the moon, with the sheet around its pole that begins where the tiles end, at 60 degrees. */
private enum MoonPole(val letter: String, val sign: Int) derives CanEqual {
  case North extends MoonPole("N", 1)
  case South extends MoonPole("S", -1)

  def placesOfTile(tile: PdsImage): Places = action => {
    val inDegree = tile.number("MAP_RESOLUTION")
    val top = tile.number("LINE_PROJECTION_OFFSET")
    val left = tile.number("SAMPLE_PROJECTION_OFFSET")
    val around = Array.tabulate(tile.columns)(column => Star.towards(Math.toRadians((column - left) / inDegree), 0))
    tile.foreachRow { (row, values) =>
      val latitude = Math.toRadians((top - row) / inDegree)
      val (up, out) = (Math.sin(latitude), Math.cos(latitude))
      for (column <- values.indices if values(column) > 0) action(Pga3dVector(around(column).x * out, around(column).y * out, up), values(column))
    }
  }

  /** stereographic, seen from over the pole: the near side is below in the north, above in the south */
  def placesOfSheet(sheet: PdsImage): Places = action => {
    val middle = sheet.number("LINE_PROJECTION_OFFSET")
    val inRadii = sheet.number("MAP_SCALE") / 1_737_400 / 2
    sheet.foreachRow { (row, values) =>
      val x = (row - middle) * inRadii * sign
      for (column <- values.indices if values(column) > 0) {
        val y = (column - middle) * inRadii
        val share = 1 / (1 + x * x + y * y)
        action(Pga3dVector(2 * x * share, 2 * y * share, sign * (2 * share - 1)), values(column))
      }
    }
  }

  /** over half a degree to its side */
  def meanAtJoint(all: ArraySeq[Places], inTile: Boolean): Double = {
    val joint = Math.sin(Math.toRadians(60))
    val end = Math.sin(Math.toRadians(if (inTile) 59.5 else 60.5))
    var sum = 0.0
    var count = 0L
    for (places <- all) places { (place, value) =>
      val height = place.z * sign
      if (height > Math.min(joint, end) && height < Math.max(joint, end)) {
        sum += value
        count += 1
      }
    }
    sum / count
  }
}
