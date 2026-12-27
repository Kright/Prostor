package me.kright.prostor.natives

/** our build of libktx in place of LWJGL's: `natives/DESIGN.md` */
object KtxNatives {
  /** without its `-linux` or `-windows` */
  val artifact: String = "prostor-ktx-natives"

  /** The version of KTX-Software and the number of our build of it. It names the folder of the unpacked library, so another library has another number, and a new version of the engine alone has not. */
  val build: String = "5.0.0-rc2-1"
}
