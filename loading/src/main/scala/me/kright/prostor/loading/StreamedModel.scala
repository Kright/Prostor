package me.kright.prostor.loading

import me.kright.prostor.scene.SceneModel

/** What a [[WorldStreamer]] brings to the scene: a [[LeveledModel]], or a [[MadeModel]]. [[show]] and [[close]] are for the loop, all else for any thread. */
private[loading] trait StreamedModel extends AutoCloseable {
  /** null before the first [[show]] */
  def model: SceneModel | Null

  /** null while nobody knows */
  def sizeAt(grain: Double): StreamedSize | Null

  def costOf(grain: Double): LevelCost

  /** @return whether there is something to show */
  def prepare(grain: Double): Boolean

  def show(): Boolean
}


private[loading] object StreamedModel {
  given CanEqual[StreamedModel | Null, Null] = CanEqual.derived
}
