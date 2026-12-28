package me.kright.prostor.nature

/** how a plant grows */
enum PlantHabit derives CanEqual {
  /** boughs that divide, with leaves around a rounded crown */
  case Broadleaf
  /** tiers of flat boughs, longest near the ground */
  case Spruce
  /** a bare trunk, and tufts of long needles on top */
  case Pine
  /** boughs without leaves */
  case Bare
  /** many stems from the ground */
  case Bush
}
