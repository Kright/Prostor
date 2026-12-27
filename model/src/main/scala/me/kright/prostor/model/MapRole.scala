package me.kright.prostor.model

/** What the texels of a map mean, so how its mips are made: `Data` are averaged as they are. */
enum MapRole derives CanEqual {
  case Color, Normal, Data
}
