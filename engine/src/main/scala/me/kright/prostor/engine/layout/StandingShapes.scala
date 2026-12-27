package me.kright.prostor.engine.layout

import me.kright.prostor.scenefile.LayoutShape
import me.kright.prostor.model.{Model, Placement}
import me.kright.prostor.scene.{Scene, SceneModel}

import java.lang.foreign.Arena
import scala.collection.mutable
import scala.util.Using

/** The shapes of a [[StandingLayout]]: one mesh for all things of equal ones, made by the first and closed with the last of them. They are made here and now, and not by an executor
 * as models are: a side that follows the mouse would be a magenta box meanwhile. */
private[engine] final class StandingShapes(scene: Scene) {
  private val shapes = mutable.HashMap[LayoutShape, StandingShape]()
  /** made for the first that has one */
  private lazy val grid = ShapeGrid.texture(using Arena.ofAuto())

  def count: Int = shapes.size

  def enter(shape: LayoutShape, thing: StandingThing): Unit = {
    val standing = shapes.getOrElseUpdate(shape, new StandingShape(load(shape)))
    standing.things += 1
    thing.dress(scene.add(standing.model, Placement.id, thing.node), isWhole = true)
  }

  /** after the thing has got something else on, or nothing */
  def leave(shape: LayoutShape): Unit = {
    val standing = shapes(shape)
    standing.things -= 1
    if (standing.things == 0) {
      shapes.remove(shape)
      standing.model.close()
    }
  }

  private def load(shape: LayoutShape): SceneModel = Using.resource(Arena.ofShared()) { memory =>
    given Arena = memory
    val look = shape.look
    scene.load(Model(shape.kind.mesh(shape.word, shape.size), if (shape.hasGrid) look.copy(baseColorMap = grid, uv = ShapeGrid.uv) else look))
  }
}


/** @param model of `things` things */
private final class StandingShape(val model: SceneModel) {
  var things = 0
}
