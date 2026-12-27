package me.kright.prostor.importer

final case class Bc7Mode(subsets: Int = 1, partitionBits: Int = 0, rotationBits: Int = 0, selectionBits: Int = 0, colorBits: Int, alphaBits: Int = 0,
                         endpointPBits: Boolean = false, sharedPBits: Boolean = false, indexBits: Int, secondIndexBits: Int = 0)
