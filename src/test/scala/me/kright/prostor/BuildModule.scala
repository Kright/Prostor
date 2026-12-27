package me.kright.prostor

/** @param folder from the root */
final case class BuildModule(name: String, folder: String, isPublished: Boolean, dependencies: Vector[BuildDependency])
