package me.kright.prostor.view

import me.kright.gametools.pga3d.geom.Pga3dRectangle

/** A part of what the frames of two monitors hide between their pictures. It is drawn for the glare and shown nowhere.
 *
 * @param screen as if a display were there, in metres of the pose
 * @param width  in pixels of the picture, as `height` is; none is finer than those of its neighbours
 * @param beside the display to the left of it, in the picture */
final case class HiddenStrip(screen: Pga3dRectangle, width: Int, height: Int, beside: DisplayArea) derives CanEqual
