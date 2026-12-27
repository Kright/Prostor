package me.kright.prostor.vulkan

/** `require` for what runs every frame: that one makes an object of its message at every call, and it may stay */
private[vulkan] inline def inlineRequire(condition: Boolean)(inline message: String): Unit = {
  if (!condition) throw new IllegalArgumentException(message)
}
