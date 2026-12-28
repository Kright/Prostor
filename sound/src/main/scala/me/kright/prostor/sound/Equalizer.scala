package me.kright.prostor.sound

import me.kright.prostor.sound.mixing.StateFilter

import scala.collection.immutable.ArraySeq

/** What lies low, what lies high and bands between, each louder or quieter: headphones, small speakers, a radio.
 *
 * @param lowDb  below 200 Hz
 * @param highDb above 4 kHz */
final class Equalizer(lowDb: Double = 0, highDb: Double = 0, bands: ArraySeq[EqualizerBand] = ArraySeq.empty) extends SoundEffect {
  private val left = filters()
  private val right = filters()

  def process(left: Array[Float], right: Array[Float]): Unit = {
    var i = 0
    while (i < this.left.length) {
      this.left(i).process(left)
      this.right(i).process(right)
      i += 1
    }
  }

  private def filters(): Array[StateFilter] = {
    val low = new StateFilter
    low.lowShelf(StateFilter.warped(200), lowDb)
    val high = new StateFilter
    high.highShelf(StateFilter.warped(4000), highDb)
    val between = for (band <- bands) yield {
      val filter = new StateFilter
      filter.bell(StateFilter.warped(band.hertz), Math.sqrt(2) / band.octaves, band.db)
      filter
    }
    (low +: between :+ high).toArray
  }
}
