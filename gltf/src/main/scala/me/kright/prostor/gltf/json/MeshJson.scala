package me.kright.prostor.gltf.json

import scala.collection.immutable.ArraySeq

final case class MeshJson(name: Option[String] = None, primitives: ArraySeq[PrimitiveJson] = ArraySeq.empty)
