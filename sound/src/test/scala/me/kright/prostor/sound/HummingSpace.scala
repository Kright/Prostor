package me.kright.prostor.sound

import me.kright.gametools.pga3d.Pga3dPoint

/** answers with a full output from the left for as long as it is asked, and lets a tenth of the power past */
final class HummingSpace(isFailing: Boolean = false) extends SoundSpace {
  var asked = 0
  var place = Pga3dPoint(0, 0, 0)
  var cuts = 0
  var busGain = 0.0
  var heardAt = Pga3dPoint(0, 0, 0)

  def hear(heard: SpaceBlock): Unit = {
    busGain = heard.busGain
    heardAt = Pga3dPoint(heard.x, heard.y, heard.z)
    val source = heard.source
    if (source != null) {
      source.passing = 0.1
      source.behind = "a hill"
    }
  }

  override def answer(listener: SpaceListener): Boolean = {
    asked += 1
    if (isFailing) throw new IllegalStateException("no walls")
    place = Pga3dPoint(listener.x, listener.y, listener.z)
    if (listener.isCut) cuts += 1
    for (i <- listener.left.indices) listener.left(i) += (listener.from + (listener.to - listener.from) * i / listener.left.length).toFloat
    true
  }
}
