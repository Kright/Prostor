package me.kright.prostor.scene

/** Shaders that were made while a frame waited.
 *
 * @param cause what has asked for them
 * @param count of programs, a vertex and a fragment shader each */
final case class ShaderHalt(cause: String, count: Int, seconds: Double)
