package me.kright.prostor.loading

import me.kright.prostor.model.ModelException
import me.kright.prostor.scene.{Scene, SceneLimitException, SceneLimits}

/** Reads one model at one [[GrainStep]] and copies it to the card, beside the loop.
 *
 * @param wanted the step that `step` leads to
 * @param isAnew it is opened again, though something is there */
private[loading] final class StreamTask(val thing: StreamedThing, val step: Int, val wanted: Int, isAnew: Boolean, scene: Scene, limits: SceneLimits) {
  val work: BackgroundWork[StreamTask.Result] = new BackgroundWork(() => make())

  private def make(): StreamTask.Result = {
    val known = if (isAnew) null else thing.held
    try {
      if (known != null) prepare(known) else makeFirst()
    } catch {
      // its file is spoilt, and made anew by who opens it
      case _: ModelException if thing.isCached => makeFirst()
    }
  }

  private def makeFirst(): StreamTask.Result = {
    val model = thing.open()
    try {
      val coarsest = model.sizeAt(GrainStep.grainOf(GrainStep.coarsest))
      if (coarsest != null) requirePossible(SceneSize(coarsest.geometry, coarsest.images.map(_.bytes).sum))
      // until it was opened nobody knew what it takes
      if (model.costOf(GrainStep.grainOf(step)).comes.isWithin(WorldPlanner.leftOf(scene, limits))) prepare(model) else StreamTask.Result(model, isPrepared = false, isRefused = false)
    } catch {
      case e: Throwable =>
        model.close()
        throw e
    }
  }

  private def prepare(model: StreamedModel): StreamTask.Result =
    try StreamTask.Result(model, isPrepared = model.prepare(GrainStep.grainOf(step)), isRefused = false) catch {
      case _: SceneLimitException => StreamTask.Result(model, isPrepared = false, isRefused = true)
    }

  private def requirePossible(least: SceneSize): Unit = {
    if (!least.isWithin(SceneSize(limits.geometry, limits.imageBytes))) {
      throw new ModelException(thing.name, place = "", s"it takes ${least.geometry} and ${least.imageBytes} bytes of images at its coarsest, and the `sceneLimits` have room for ${limits.geometry} and ${limits.imageBytes}")
    }
  }
}


private[loading] object StreamTask {
  /** @param isRefused there was no room, or no hole that is long enough */
  final case class Result(model: StreamedModel, isPrepared: Boolean, isRefused: Boolean)
}
