package me.kright.prostor.editor

/** The heads of the bar at the top, from left to right, with the words and in the order of Blender. */
private[editor] enum EditorMenu derives CanEqual {
  case File, Edit, View, Select, Add, Object, Sky, Help
}
