package me.kright.prostor.scene

/** Whether something is in maps of shadows, or why not. */
enum CasterState derives CanEqual {
  /** in those of what stands still */
  case Still
  /** in those of what moves */
  case Moving
  case Blended
  case Marking
  /** of a lamp: [[Scene.lens]] */
  case Lens
  /** @param by the node whose [[Scene.seenIn]] leaves out shadows */
  case NotForShadows(by: SceneNode)
  /** the scene was made without a `lighting` */
  case NoLighting

  def text: String = this match {
    case Still => "casts a shadow, as what stands still"
    case Moving => "casts a shadow, as what moves"
    case Blended => "casts no shadow: it is blended"
    case Marking => "casts no shadow: it is a marking"
    case Lens => "casts no shadow: it is the lens of a lamp"
    case NotForShadows(by) => s"casts no shadow: `seenIn` of $by leaves them out"
    case NoLighting => "casts no shadow: the scene has no `lighting`"
  }
}
