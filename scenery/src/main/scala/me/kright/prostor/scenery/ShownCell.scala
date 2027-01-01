package me.kright.prostor.scenery

import me.kright.prostor.model.WorldCell


final case class ShownCell(cell: WorldCell, detail: CellDetail) derives CanEqual
