package me.kright.prostor.loading

/** @param step   a [[GrainStep]]: the coarsest for what is not there yet
 * @param wanted the one that it is on the way to
 * @param comes  beside all that is there, as far as anybody knows */
private[loading] final case class PlannedLoad(thing: StreamedThing, step: Int, wanted: Int, comes: SceneSize) derives CanEqual
