package me.kright.prostor.scenery

import me.kright.prostor.nature.Land
import me.kright.prostor.region.Region

/** The ground of a region as a [[Land]]: what one stands on or flies over. */
object SceneryLand {
  /** the ground, or the water where it is higher */
  def of(region: Region): Land = Land((x, z) => Math.max(region.heights.bed(x, z), region.heights.water(x, z)))
}
