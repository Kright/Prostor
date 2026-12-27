package me.kright.prostor.model

/** @param smooth false shows texels as squares */
final class Texture(val image: Image, val wrapU: Wrap, val wrapV: Wrap, val smooth: Boolean)

object Texture {
  given CanEqual[Texture | Null, Null] = CanEqual.derived
}
