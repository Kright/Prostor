package me.kright.prostor.loading

/** Whose a [[StreamedPart]] is that no program has added. */
private[loading] final case class CellOwner(world: CellWorld, group: CellGroup)


private[loading] object CellOwner {
  given CanEqual[CellOwner | Null, Null] = CanEqual.derived
}
