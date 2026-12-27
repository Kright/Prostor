package me.kright.prostor.editor

import me.kright.gametools.pga3d.Pga3dVector
import me.kright.prostor.engine.ProstorApp

/** Boxes around what is chosen, and marks of the places. */
private[editor] final class ChosenBoxes(app: ProstorApp, scene: EditedScene, chosen: ChosenThings, states: ThingStates, sight: ThingSight) {
  /** over the world, between `nextFrame` and `draw` */
  def draw(): Unit = {
    for (name <- chosen.names) {
      val box = sight.modelBoxOf(name)
      if (box != null) {
        val place = scene.standing.node(name).inWorld()
        for (edge <- box.edges) app.lines.add(place(edge.a), place(edge.b), ChoiceColors.of(chosen, name))
      }
    }
    for (thing <- scene.standing.layout.things.valuesIterator if thing.isPlace && !states.isHidden(thing.name)) {
      val place = scene.standing.node(thing.name).inWorld()
      val color = ChoiceColors.of(chosen, thing.name)
      for (way <- ChosenBoxes.ways) app.lines.add(place.pose.origin - way, place.pose.origin + way, color)
      // where it looks
      app.lines.add(place.pose.origin, place.pose.origin + place.pose.axisZ * ChosenBoxes.ahead, color)
    }
  }
}


private object ChosenBoxes {
  /** metres */
  private inline val half = 0.25
  private inline val ahead = 0.75
  private val ways = Array(Pga3dVector(half, 0, 0), Pga3dVector(0, half, 0), Pga3dVector(0, 0, half))
}
