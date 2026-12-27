package me.kright.prostor.scene

import me.kright.prostor.glsl.GlslPiece


/** How lamps and shadows get to surfaces. The shaders of a scene are compiled with the functions of one, as with those of an `Environment`;
 * what they read is given with every draw, a [[FrameLight]]. */
trait SceneLighting {
  /** Functions over data of its own, places in metres from the origin of the frame:
   * {{{
   * float sunShare(uvec2 light, int number, vec3 place, vec3 triangle);        // of the directional light `number` of the environment, what gets there
   * vec3 lampLight(uvec2 light, Reflector r, vec3 place, vec3 triangle,        // cd/m² towards the eye from all lamps
   *                vec3 pixelX, vec3 pixelY);
   * }}}
   * triangle: the unit normal of the triangle the place is on, towards the eye, not interpolated. `sunShare` takes 0 too, for a place in the
   * air: smoke, haze. The light of lamps there has no reflector and is no matter of this one.
   * pixelX, pixelY: metres that the pixel covers at the place, `dFdx` and `dFdy` of it; a surface that is seen in another one has none of its own */
  def glsl: GlslPiece

  /** For the vertices of what is a [[Scene.lens]]:
   * {{{
   * vec3 lensGlow(uvec2 light, int lens, GpuView view);                        // cd/m² of it towards the eye
   * }}} */
  def lensGlsl: GlslPiece

  /** For [[SceneView]]`.SunMaps` and `Lamps`, null if there is nothing to tell of; places as in [[glsl]]:
   * {{{
   * vec3 sunMapsAt(uvec2 light, vec3 place);                                   // of the maps that are read: the number of the level times its share, the share of precise boxes, that of none
   * int lampsAt(uvec2 light, vec3 place);                                      // how many are gone through
   * }}} */
  def viewGlsl: GlslPiece | Null = null
}
