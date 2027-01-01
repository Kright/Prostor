package me.kright.prostor.region

/** A bridge from its one end to the other, through all cells that it crosses.
 *
 * @param piers     metres from its beginning to the middle of each, in order
 * @param pierWidth metres along the bridge
 * @param isArched  from pier to pier by an arch, else by a beam
 * @param isStone   with a parapet of stone and not a railing */
final case class BridgeSpan(length: Double, piers: Array[Double], pierWidth: Double, isArched: Boolean, isStone: Boolean)
