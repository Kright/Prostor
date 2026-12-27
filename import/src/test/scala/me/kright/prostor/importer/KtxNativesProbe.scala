package me.kright.prostor.importer

import me.kright.prostor.importer.files.KtxTexture

/** a process of its own, for natives are loaded once in one */
object KtxNativesProbe {
  def main(args: Array[String]): Unit = KtxTexture.loadNatives()
}
