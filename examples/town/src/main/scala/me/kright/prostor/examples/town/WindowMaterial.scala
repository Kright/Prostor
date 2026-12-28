package me.kright.prostor.examples.town

import me.kright.prostor.model.*
import me.kright.prostor.scene.MaterialType
import me.kright.prostor.vulkan.struct.GpuStruct

/** @param lit   the share of the rooms where somebody is up and has light, 0 to 1
 * @param shops that of the shops and halls
 * @param nits  cd/m² of a wall in such a room */
final case class WindowLight(lit: Float, shops: Float, nits: Float) derives CanEqual, GpuStruct

/** A pane with its bars, and a room behind it that is not there: each pixel finds where its ray would meet the walls. The colour of the vertices is a code: the number of the room, which is
 * its wallpaper, lamp and hour of going to bed; that of the window with its [[WindowUse]]; its size. So a window is the same in every frame and nothing is kept for it. */
object WindowMaterial {
  /** metres, of the widest pane that the code can tell */
  val widest = 5.0

  private val glsl = s"""
    float chance(float seed, float number) { return fract(sin(seed * 91.7 + number * 47.3) * 4375.85); }

    // how much of a pixel is nearer than `half_` to a line `away` from it
    float covered(float away, float half_, float pixel) { return clamp((half_ - away) / pixel + 0.5, 0.0, 1.0); }

    ${ShopWindow.glsl}

    Surface surface(SurfacePoint at, MaterialRow row, WindowLight own) {
      vec4 code = at.color;
      at.color = vec4(1.0);
      Surface s = standardSurface(at, row);
      vec2 size = float($widest) * code.ba;
      vec2 p = at.uv * size;                     // metres from the lower left corner
      vec2 grown = max(fwidth(p), vec2(1e-4));
      float pixel = max(grown.x, grown.y);
      int bits = int(code.g * 255.0 + 0.5);
      int use = bits >> 6;
      float window = float(bits & 63) / 63.0;
      float room = floor(code.r * 255.0 + 0.5) / 255.0;       // between the corners it is not quite the same

      // the bars
      vec2 border = min(p, size - p);
      float bars = covered(min(border.x, border.y), 0.06, pixel);
      if (use == ${WindowUse.Room.ordinal}) {
        bars = max(bars, covered(abs(p.x - 0.5 * size.x), 0.035, pixel));
        bars = max(bars, covered(abs(p.y - 0.68 * size.y), 0.03, pixel));
        if (window > 0.5) bars = max(bars, covered(abs(p.y - 0.34 * size.y), 0.014, pixel));
      }
      else if (use == ${WindowUse.Church.ordinal}) {
        vec2 lattice = abs(fract(vec2(p.x + p.y, p.x - p.y) * 1.6) - 0.5) / 1.6;
        bars = max(bars, covered(min(lattice.x, lattice.y), 0.012, 1.4 * pixel));
        bars = max(bars, covered(abs(p.x - 0.5 * size.x), 0.06, pixel));
      }
      else {
        bars = max(bars, covered(abs(p.y - 0.80 * size.y), 0.03, pixel));
        if (use == ${WindowUse.Shop.ordinal} && size.x > 2.0) bars = max(bars, covered(abs(p.x - 0.5 * size.x), 0.025, pixel));
        if (use == ${WindowUse.Shop.ordinal} && size.x < 1.2) bars = max(bars, covered(p.y, 0.7, pixel));      // a door
      }

      // the way into the room: to the right, up, inwards
      vec3 right = normalize(cross(vec3(0.0, 1.0, 0.0), at.normal));
      vec3 way = vec3(-dot(at.toEye, right), -at.toEye.y, max(dot(at.toEye, at.normal), 1e-3));
      bool isRoom = use == ${WindowUse.Room.ordinal};
      float glass = 1.0 - bars;
      // no two panes stand quite even
      vec2 bend = 0.014 * (vec2(chance(window, 31.0), chance(window, 32.0)) - 0.5);
      s.normal = normalize(at.normal + glass * (bend.x * right + bend.y * vec3(0.0, 1.0, 0.0)));
      s.roughness = mix(0.03, 0.55, bars);
      // at night the lamp goes out
      float isLit = step(isRoom ? chance(room, 21.0) : 0.98 * chance(room, 21.0), isRoom ? own.lit : own.shops) * step(1e-4, isRoom ? own.lit : own.shops);
      if (use == ${WindowUse.Shop.ordinal}) {
        Shop shop = shopBehind(p, size, way, room, window, pixel);
        vec3 light = own.nits * (0.7 + 0.8 * chance(room, 24.0)) * mix(vec3(1.0, 0.62, 0.30), vec3(1.0, 0.78, 0.52), chance(room, 22.0));
        s.emission = glass * isLit * light * shop.lit;
        s.color = mix(shop.byDay, vec3(0.05, 0.05, 0.045), bars);
        return s;
      }

      vec3 low = vec3(-0.9, isRoom ? -0.9 : -0.6, 0.0);
      vec3 high = vec3(size.x + 0.9, size.y + 0.55, isRoom ? 3.0 + 2.0 * chance(room, 1.0) : 4.5);
      vec3 from = vec3(p, 0.0);
      vec3 span = (mix(low, high, step(0.0, way)) - from) / mix(way, vec3(1e-5), lessThan(abs(way), vec3(1e-5)));
      float far = min(span.x, min(span.y, span.z));
      vec3 met = from + far * way;

      vec3 paper = mix(mix(vec3(0.72, 0.58, 0.38), vec3(0.50, 0.58, 0.50), chance(room, 2.0)), vec3(0.68, 0.34, 0.24), step(0.8, chance(room, 3.0)));
      vec3 color = paper;
      vec3 facing;
      if (far == span.y) {
        color = way.y > 0.0 ? vec3(0.78, 0.75, 0.68) : vec3(0.26, 0.15, 0.08);
        facing = vec3(0.0, -sign(way.y), 0.0);
      }
      else if (far == span.x) facing = vec3(-sign(way.x), 0.0, 0.0);
      else {
        facing = vec3(0.0, 0.0, -1.0);
        if (isRoom) {
          // a picture on the wall and a cupboard under it
          vec2 frame_ = abs(met.xy - vec2(size.x * (0.2 + 0.6 * chance(room, 4.0)), 0.55 * size.y));
          if (max(frame_.x - 0.1 * window, frame_.y) < 0.3) color = mix(vec3(0.10, 0.12, 0.16), vec3(0.5, 0.3, 0.1), chance(room, 5.0));
          if (met.y < 0.1 && abs(met.x - size.x * chance(room, 6.0)) < 0.8) color = vec3(0.12, 0.06, 0.03);
        }
      }
      // a lamp under the ceiling
      vec3 lamp = vec3(0.5 * size.x, high.y - 0.65, 0.5 * high.z);
      vec3 toLamp = lamp - met;
      float light = 1.5 * max(dot(facing, normalize(toLamp)), 0.0) / (dot(toLamp, toLamp) + 0.4) + 0.35;
      vec3 seen = color * light;
      vec3 past = lamp - from;
      float along = dot(past, way) / dot(way, way);
      if (isRoom && along > 0.0 && along < far) seen = mix(seen, vec3(9.0), covered(length(past - along * way), 0.17, pixel * 1.5 + 0.03));

      // curtains at the sides, and here and there one before all of the window
      float curtains = 0.0;
      vec3 cloth = vec3(0.0);
      if (isRoom) {
        float opened = chance(window, 11.0) < 0.22 ? 0.0 : 0.12 + 0.5 * chance(window, 12.0);
        float aside = abs(p.x - 0.5 * size.x) / (0.5 * size.x);
        curtains = chance(room, 13.0) < 0.75 ? covered(1.0 - aside, 0.9 * (1.0 - opened) * (1.0 - 0.25 * p.y / size.y), pixel) : 0.0;
        float fold = mix(0.75 + 0.25 * sin(p.x * 70.0 + 4.0 * sin(p.y * 1.7)), 0.75, clamp(20.0 * pixel, 0.0, 1.0));
        cloth = mix(vec3(0.85, 0.80, 0.70), mix(vec3(0.62, 0.22, 0.14), vec3(0.70, 0.52, 0.22), chance(room, 15.0)), step(0.55, chance(room, 14.0))) * fold;
        seen = mix(seen, cloth * (0.55 + 0.35 * p.y / size.y), 0.92 * curtains);
        color = mix(color, cloth, curtains);
      }

      vec3 warmth = mix(vec3(1.0, 0.50, 0.17), vec3(1.0, 0.74, 0.42), chance(room, 22.0));
      if (isRoom && chance(room, 23.0) > 0.95) warmth = vec3(0.30, 0.48, 0.90);      // no lamp, a screen
      if (!isRoom) warmth = vec3(1.0, 0.68, 0.36);
      float strength = isRoom ? 0.35 + 1.1 * chance(room, 24.0) : 1.3;
      s.emission = glass * isLit * own.nits * strength * warmth * seen;
      // a little of the day comes in
      s.color = mix(color * mix(0.05, 0.42, curtains), vec3(0.72, 0.69, 0.62), bars);
      if (use == ${WindowUse.Church.ordinal}) s.color = mix(vec3(0.02), vec3(0.03), bars);
      return s;
    }"""

  /** Where the scene has rays, the houses across the street are seen in the panes. */
  val pane: MaterialType[WindowLight] = MaterialType("town window", glsl, isTraced = true) { (slot, _) =>
    WindowLight(slot.numbers("lit").toFloat, slot.numbers("shops").toFloat, slot.numbers("nits").toFloat)
  }

  /** dark until the program says so. A ray sees this alone. */
  val material: Material = Material("window", baseColor = LinearColor(0.03, 0.035, 0.04), roughness = 0.05,
    slot = MaterialSlot("town window", numbers = Map("lit" -> 0, "shops" -> 0, "nits" -> 0), maps = Map.empty))
}
