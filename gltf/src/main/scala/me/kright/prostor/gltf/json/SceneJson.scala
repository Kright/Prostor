package me.kright.prostor.gltf.json

import scala.collection.immutable.ArraySeq

final case class SceneJson(name: Option[String] = None, nodes: ArraySeq[Int] = ArraySeq.empty)
