package me.kright.prostor.scenery.green

import me.kright.prostor.region.RegionCell
import me.kright.prostor.region.site.CellSite

import scala.collection.immutable.ArraySeq

/** All that grows and stands in a cell, by the map and by a seed from its places: the same each time. For any thread, some 50 ms.
 *
 * @param isLeftHand whether they drive on the left there
 * @param isDry      whether its trees are those of a dry summer */
final class GreenPlan(plan: RegionCell, isLeftHand: Boolean, isDry: Boolean = false) {
  val site: CellSite = new CellSite(plan)
  private val planned: ArraySeq[StandingTree] = new TreePlanner(site, isDry).trees
  val streets: StreetThingPlanner = new StreetThingPlanner(site, planned, isLeftHand)
  /** those by a lamp are cut back, or their leaves would burn; one that is a guess gives way where it cannot be */
  val trees: ArraySeq[StandingTree] = planned.flatMap { tree =>
    val scale = (streets.toLamp(tree.place) - GreenPlan.toLeaves) / tree.tree.kind.crownRadius
    if (tree.tree.isBush || scale >= tree.scale) Some(tree)
    else if (scale > GreenPlan.leastScale || tree.isTold) Some(tree.copy(scale = Math.min(tree.scale, Math.max(scale, GreenPlan.leastScale))))
    else None
  }
  lazy val trains: Standings = new StandingTrainPlanner(site).trains
  lazy val cars: Standings = new StandingCarPlanner(site, isLeftHand).cars

  /** @param areAll false without bushes */
  def standing(areAll: Boolean): Standings = {
    val made = new Standings
    for (tree <- trees if areAll || !tree.tree.isBush)
      made.add(tree.tree.sources(tree.shape), site.standing(tree.place, tree.yaw, tree.scale, sunk = 0.05))
    made
  }
}


private object GreenPlan {
  /** metres that leaves keep away from a lamp */
  private inline val toLeaves = 2.6
  private inline val leastScale = 0.45
}
