package me.kright.prostor.scene

/** What a buffer or a texture of a scene takes of the memory of the card, in bytes.
 *
 * @param used by what is in it now */
final case class SceneMemory(label: String, used: Long, allocated: Long) derives CanEqual
