package me.kright.prostor.bench

/** what a tree has drawn of a scene
 *
 * @param picture the hash of a [[BenchPicture]] */
final case class SceneShot(picture: String, facts: FrameFacts) derives CanEqual {
  def text: String = s"$picture\n${facts.text}"
}


object SceneShot {
  def parse(text: String): SceneShot = {
    val lines = text.linesIterator.toSeq
    SceneShot(lines.head, FrameFacts.parse(lines.tail))
  }
}
