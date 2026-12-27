package me.kright.prostor.scene

import scala.collection.mutable.ArrayBuffer

final case class ToldMap(tag: Int, commands: Int, isWhole: Boolean) derives CanEqual

/** writes down what it is told */
final class ToldMaps extends ShadowMapOwner {
  val drawn: ArrayBuffer[ToldMap] = ArrayBuffer()

  override def drawn(tag: Int, commands: Int, isWhole: Boolean): Unit = drawn += ToldMap(tag, commands, isWhole)
}
