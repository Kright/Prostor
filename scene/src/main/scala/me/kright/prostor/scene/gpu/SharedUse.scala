package me.kright.prostor.scene.gpu

/** of [[SharedResources]], which locks it while the value is made */
private[scene] final class SharedUse[V] {
  var users = 0
  var value: V | Null = null
}
