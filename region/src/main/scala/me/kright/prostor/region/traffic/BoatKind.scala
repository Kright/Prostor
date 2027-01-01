package me.kright.prostor.region.traffic

/** Boats by how they sail.
 *
 * @param room  metres to the bank that it keeps
 * @param speed m/s
 * @param turn  radians a second at the most
 * @param seenTo metres from the eye to where it goes about
 * @param widest metres to the bank where one is met at first: what is of canals begins in one */
enum BoatKind(val length: Double, val half: Double, val room: Double, val speed: Double, val turn: Double, val seenTo: Double, val widest: Double = 1e9) derives CanEqual {
  /** with two decks, for those who look at a city from the water */
  case Ship extends BoatKind(32, 3.3, 22, 3.0, 0.05, seenTo = 1500)
  case Launch extends BoatKind(7.5, 1.25, 11, 5.0, 0.22, seenTo = 1500)
  /** of a town whose streets are canals: that for everybody, and that for guests, whose oarsman stands behind */
  case WaterBus extends BoatKind(21, 2.1, 8, 3.2, 0.12, seenTo = 1000, widest = 45)
  case Gondola extends BoatKind(10.8, 0.72, 3, 1.3, 0.3, seenTo = 550, widest = 30)
}
