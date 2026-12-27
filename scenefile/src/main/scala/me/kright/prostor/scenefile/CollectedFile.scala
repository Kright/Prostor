package me.kright.prostor.scenefile

import java.nio.file.Path

/** One of those that a scene needs.
 *
 * @param from whole and normal
 * @param way  to its copy, from the folder of the collected scene, with `/`
 * @param bytes of it when it was looked for */
final class CollectedFile(val from: Path, val way: String, val bytes: Long) {
  override def toString: String = s"$from as $way"
}
