package me.kright.prostor.model

/** What a material type of the program needs. */
final case class MaterialSlot(name: String, numbers: Map[String, Double], maps: Map[String, SlotMap])

object MaterialSlot {
  given CanEqual[MaterialSlot | Null, Null] = CanEqual.derived
}
