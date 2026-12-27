package me.kright.prostor.examples.drift

/** From where the car is seen: a camera that follows it, the seat of its driver, somebody who stands at the edge of the square. */
enum DriftView derives CanEqual {
  case behind, seat, aside

  def next: DriftView = DriftView.fromOrdinal((ordinal + 1) % DriftView.values.length)
}
