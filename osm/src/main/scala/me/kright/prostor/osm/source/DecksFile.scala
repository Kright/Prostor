package me.kright.prostor.osm.source

import me.kright.gametools.flatarray.FlatArray
import me.kright.gametools.mathutil.FastRange
import me.kright.prostor.region.*

import java.nio.file.Path
import scala.collection.immutable.ArraySeq
import scala.collection.mutable

/** Heights of bridges on the disk. */
private[osm] object DecksFile {
  def write(decks: BridgeDecks, file: Path): Unit =
    WholeFile.writeData(file) { out =>
      out.writeInt(decks.spans.length)
      for (span <- decks.spans) {
        out.writeDouble(span.length)
        out.writeDouble(span.pierWidth)
        out.writeBoolean(span.isArched)
        out.writeBoolean(span.isStone)
        out.writeInt(span.piers.length)
        span.piers.foreach(out.writeDouble)
      }
      out.writeInt(decks.pieces.size)
      for (((from, to), piece) <- decks.pieces) {
        out.writeLong(from)
        out.writeLong(to)
        out.writeInt(piece.span)
        out.writeInt(piece.points.size)
        for (i <- FastRange(piece.points.size * 5)) out.writeDouble(piece.points.array(i))
      }
      out.writeInt(decks.ways.size)
      decks.ways.foreach(out.writeLong)
    }

  def read(file: Path): BridgeDecks =
    WholeFile.readData(file) { in =>
      val spans = ArraySeq.fill(in.readInt()) {
        val (length, pierWidth, isArched, isStone) = (in.readDouble(), in.readDouble(), in.readBoolean(), in.readBoolean())
        BridgeSpan(length, Array.fill(in.readInt())(in.readDouble()), pierWidth, isArched, isStone)
      }
      val pieces = mutable.HashMap.empty[(Long, Long), DeckPiece]
      for (_ <- 0 until in.readInt()) {
        val nodes = (in.readLong(), in.readLong())
        val span = in.readInt()
        val points = FlatArray[DeckPoint](in.readInt())
        for (i <- FastRange(points.size * 5)) points.array(i) = in.readDouble()
        pieces(nodes) = new DeckPiece(span, points)
      }
      new BridgeDecks(spans, pieces, Set.fill(in.readInt())(in.readLong()))
    }
}
