package me.kright.prostor.scene

/** @param bit of [[ObjectBounds.seenIn]] and of [[CullView]]; an object is seen if they have one in common */
enum ViewKind(val bit: Int) derives CanEqual {
  case Display extends ViewKind(1)
  case Mirror extends ViewKind(2)
  /** a map of what stands still: an object is in this kind or the next one, as [[CasterTrack]] tells; when nobody tracks, all stand still */
  case StillShadow extends ViewKind(4)
  case Ray extends ViewKind(8)
  /** a map of what moves */
  case MovingShadow extends ViewKind(16)
  /** both */
  case Shadow extends ViewKind(4 | 16)
}


object ViewKind {
  val all: Int = values.foldLeft(0)(_ | _.bit)
}
