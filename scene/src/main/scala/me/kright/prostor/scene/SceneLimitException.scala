package me.kright.prostor.scene

/** A mesh or an image does not fit into the [[SceneLimits]]. The scene is as it was before.
 *
 * @param what  the mesh or the image
 * @param bytes that it takes */
final class SceneLimitException(val what: String, val bytes: Long, message: String) extends IllegalStateException(message)
