package me.kright.prostor.osm

import me.kright.prostor.model.CellRange
import me.kright.prostor.osm.source.DecksFile
import me.kright.prostor.region.*
import org.scalatest.funsuite.AnyFunSuite

import java.nio.file.Files
import scala.collection.immutable.ArraySeq

class DecksFileSuite extends AnyFunSuite {
  private def pointsOf(decks: BridgeDecks, street: Street): IndexedSeq[DeckPoint] = {
    val line = decks.line(street.line, street.nodes)
    (0 until line.size).map(line(_))
  }

  test("a bridge through several cells is one, and is the same from the disk") {
    val plans = ArraySeq.from(InventedTowns.town().plans(CellRange(-1, -1, 0, 0, RegionCell.side)).values)
    val decks = plans.head.decks
    val file = Files.createTempFile("bridges", ".decks").nn
    try {
      DecksFile.write(decks, file)
      val read = DecksFile.read(file)
      for (plan <- plans; street <- plan.streets if street.isBridge) {
        assert(read.carries(street) && pointsOf(read, street) == pointsOf(decks, street))
        val span = read.spanOf(street.nodes(0), street.nodes(1))
        assert(span != null && Math.abs(span.length - 200) < 1)
      }
      assert(read.spans.length == decks.spans.length && decks.spans.length == 2)
    } finally Files.delete(file)
  }
}
