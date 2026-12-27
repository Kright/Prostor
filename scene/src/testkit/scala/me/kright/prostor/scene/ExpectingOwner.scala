package me.kright.prostor.scene

/** expects of each map as many as the largest has needed */
final class ExpectingOwner extends ShadowMapOwner {
  var expected: Int = 0

  override def drawn(tag: Int, commands: Int, isWhole: Boolean): Unit = expected = Math.max(expected, commands)
}
