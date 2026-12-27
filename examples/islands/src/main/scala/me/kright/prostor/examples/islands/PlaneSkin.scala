package me.kright.prostor.examples.islands

import me.kright.prostor.model.{LinearColor, Material}

import scala.collection.immutable.ArraySeq

/** What the wings, the body and the tail are covered with. Both mirror the islands where rays are on, the lacquer 4 % of their light and the metal 91 %. */
enum PlaneSkin derives CanEqual {
  case Lacquer
  /** polished aluminium without paint */
  case Aluminium

  /** @param lacquer one of the paints of [[PlaneModel]] */
  def on(lacquer: Material): Material = this match {
    case Lacquer => lacquer
    case Aluminium => lacquer.copy(baseColor = LinearColor(0.912, 0.914, 0.920), metallic = 1, roughness = 0.07)
  }
}


object PlaneSkin {
  /** the materials of [[PlaneModel]] that it is instead of */
  val paints: ArraySeq[String] = ArraySeq("red paint", "cream paint")
}
