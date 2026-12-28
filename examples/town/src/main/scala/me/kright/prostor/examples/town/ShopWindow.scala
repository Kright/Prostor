package me.kright.prostor.examples.town

/** What is behind the glass of a shop, for `WindowMaterial`: flat things in layers at their own distances behind the pane, before a wall with shelves. */
object ShopWindow {
  /** needs `chance` */
  val glsl: String = s"""
    // of a colour 1, by night in the light of the shop and by day in what comes in from the street
    struct Shop { vec3 lit; vec3 byDay; };

    float shopPart(float outside, float pixel) { return clamp(0.5 - outside / pixel, 0.0, 1.0); }

    float shopBox(vec2 away, vec2 half_) { return max(abs(away.x) - half_.x, abs(away.y) - half_.y); }

    float shopOval(vec2 away, vec2 half_) { return (length(away / half_) - 1.0) * min(half_.x, half_.y); }

    float shopBar(vec2 at, vec2 from, vec2 to, float half_) {
      vec2 way = to - from;
      return length(at - from - way * clamp(dot(at - from, way) / dot(way, way), 0.0, 1.0)) - half_;
    }

    // of cloth, bindings, labels
    vec3 shopTint(float seed) {
      const vec3 tints[6] = vec3[](vec3(0.30, 0.08, 0.06), vec3(0.07, 0.10, 0.17), vec3(0.45, 0.31, 0.13), vec3(0.60, 0.54, 0.42), vec3(0.10, 0.17, 0.11), vec3(0.22, 0.14, 0.09));
      return tints[int(seed * 5.999)];
    }

    vec4 shopOver(vec4 below, vec3 color, float cover) { return vec4(mix(below.rgb, color, cover), max(below.a, cover)); }

    // Things in a row on y = 0, metres; alpha is how much of the pixel they cover. Those nearest to the pane show their face.
    vec4 shopGoods(int trade, vec2 at, float seed, bool isNear, float pixel) {
      float every = trade == ${Trade.Bread.ordinal} ? 0.31 : trade == ${Trade.Books.ordinal} ? (isNear ? 0.27 : 0.052) : trade == ${Trade.Bottles.ordinal} ? 0.125 : 0.44;
      float number = floor(at.x / every);
      float one = chance(seed + 0.137 * number, 1.0);
      float two = chance(seed + 0.137 * number, 2.0);
      vec2 own = vec2(at.x - (number + 0.5) * every, at.y);
      vec4 thing = vec4(0.0);
      vec3 usual = vec3(0.25, 0.17, 0.10);
      if (trade == ${Trade.Bread.ordinal}) {
        // long loaves and round ones, cut across
        vec2 half_ = one < 0.6 ? vec2(0.135, 0.055) : vec2(0.10, 0.085);
        float cut = smoothstep(0.30, 0.42, abs(fract((own.x + 0.5 * own.y) * 15.0) - 0.5));
        usual = mix(vec3(0.42, 0.22, 0.08), vec3(0.58, 0.36, 0.15), two);
        thing = shopOver(thing, usual * (0.65 + 4.0 * own.y) * (1.0 + 0.35 * cut * step(own.y, 1.6 * half_.y)), shopPart(shopOval(own - vec2(0.0, half_.y), half_), pixel));
      }
      else if (trade == ${Trade.Books.ordinal} && isNear) {
        vec2 half_ = vec2(0.075 + 0.025 * one, 0.11 + 0.03 * two);
        vec3 cover = shopTint(two);
        thing = shopOver(thing, cover, shopPart(shopBox(own - vec2(0.0, half_.y), half_), pixel) * step(one, 0.85));
        thing.rgb = mix(thing.rgb, mix(vec3(0.62, 0.56, 0.42), cover, 0.25), shopPart(shopBox(own - vec2(0.0, 1.45 * half_.y), vec2(0.6, 0.13) * half_), pixel));
      }
      else if (trade == ${Trade.Books.ordinal}) {
        usual = vec3(0.24, 0.18, 0.12);
        float high = 0.20 + 0.10 * two;
        thing = shopOver(thing, shopTint(one) * (1.0 + 0.8 * step(abs(own.y - 0.75 * high), 0.012)), shopPart(shopBox(own - vec2(0.0, 0.5 * high), vec2(0.024, 0.5 * high)), pixel));
      }
      else if (trade == ${Trade.Bottles.ordinal}) {
        float high = 0.24 + 0.08 * one;
        float half_ = mix(0.013, 0.036 + 0.01 * two, smoothstep(0.0, 0.06, 0.72 * high - own.y));
        vec3 glass = mix(vec3(0.04, 0.09, 0.04), vec3(0.20, 0.09, 0.03), step(0.5, two));
        glass = mix(glass, vec3(0.55, 0.49, 0.36), step(abs(own.y - 0.3 * high), 0.035));
        usual = vec3(0.16, 0.14, 0.08);
        thing = shopOver(thing, glass + 0.35 * shopPart(abs(own.x + 0.4 * half_) - 0.004, pixel), shopPart(max(abs(own.x) - half_, own.y - high), pixel));
      }
      else {
        // a pot, leaves, and blooms of one colour
        float high = 0.30 + 0.30 * one * (isNear ? 1.0 : 0.4);
        thing = shopOver(thing, vec3(0.32, 0.15, 0.08), shopPart(max(abs(own.x) - 0.07 - 0.15 * own.y, own.y - 0.17), pixel));
        vec2 tufts = own * 24.0 + vec2(0.5 * mod(floor(own.y * 24.0), 2.0), 0.0);
        vec2 tuft = floor(tufts);
        float leaf = chance(seed + tuft.x * 0.31 + tuft.y * 0.077, 3.0);
        vec3 bloom = two < 0.3 ? vec3(0.60, 0.10, 0.09) : two < 0.55 ? vec3(0.62, 0.55, 0.45) : two < 0.8 ? vec3(0.55, 0.22, 0.30) : vec3(0.62, 0.42, 0.08);
        float isBloom = shopPart(length(fract(tufts) - 0.5) - 0.46, 24.0 * pixel) * step(0.66, leaf) * step(0.2, own.y);
        usual = mix(vec3(0.06, 0.13, 0.04), bloom, 0.3);
        thing = shopOver(thing, mix(vec3(0.05, 0.12, 0.035) * (0.7 + 0.5 * leaf + 0.9 * (own.y - high)), bloom * (0.7 + 0.4 * leaf), isBloom), shopPart(shopOval(own - vec2(0.0, high), vec2(0.20, 0.8 * high - 0.08)) + 0.03 * leaf, pixel));
      }
      thing.rgb = mix(thing.rgb, usual, clamp(2.5 * pixel / every - 0.25, 0.0, 1.0));
      return thing;
    }

    // what stands alone in a window; y from the floor of the window
    vec4 shopPiece(int trade, vec2 at, float seed, float pixel) {
      float every = trade == ${Trade.Clothes.ordinal} ? 0.95 : trade == ${Trade.Clocks.ordinal} ? 0.42 : 2.3;
      float number = floor(at.x / every);
      float one = chance(seed + 0.137 * number, 1.0);
      vec2 own = vec2(at.x - (number + 0.5) * every, at.y);
      vec4 thing = vec4(0.0);
      if (trade == ${Trade.Clothes.ordinal}) {
        // a dummy on its stand, in a dress or a coat, some with a hat
        float y = own.y;
        float hem = one < 0.5 ? 0.35 : 0.62;
        float wide = y < 0.92 ? mix(one < 0.5 ? 0.27 : 0.19, 0.125, smoothstep(hem, 0.92, y)) : mix(0.125, 0.195, smoothstep(0.92, 1.24, y)) - 0.14 * smoothstep(1.24, 1.34, y);
        thing = shopOver(thing, vec3(0.10, 0.07, 0.05), shopPart(min(shopBox(own - vec2(0.0, 0.3), vec2(0.012, 0.3)), shopBox(own - vec2(0.0, 0.015), vec2(0.15, 0.015))), pixel));
        vec3 cloth = shopTint(chance(seed + number, 4.0));
        float fold = 0.8 + 0.25 * sin(own.x * 55.0) * smoothstep(1.0, 0.5, y) - 1.3 * abs(own.x);
        cloth = mix(cloth * fold, vec3(0.55, 0.46, 0.34), step(1.30, y));
        thing = shopOver(thing, cloth, shopPart(max(abs(own.x) - wide, max(hem - y, y - 1.42)), pixel));
        if (one > 0.4) thing = shopOver(thing, shopTint(one), shopPart(min(shopOval(own - vec2(0.0, 1.44), vec2(0.17, 0.02)), shopBox(own - vec2(0.0, 1.50), vec2(0.085, 0.06))), pixel));
      }
      else if (trade == ${Trade.Clocks.ordinal}) {
        // small ones on boards of three heights
        float foot = 0.12 + 0.16 * floor(3.0 * chance(seed + number, 5.0));
        vec2 face = own - vec2(0.0, foot + 0.15);
        thing = shopOver(thing, vec3(0.16, 0.11, 0.07), shopPart(shopBox(own - vec2(0.0, 0.5 * foot), vec2(0.17, 0.5 * foot)), pixel));
        thing = shopOver(thing, vec3(0.24, 0.12, 0.05), shopPart(shopBox(face, vec2(0.11, 0.15)), pixel));
        thing = shopOver(thing, vec3(0.62, 0.58, 0.48), shopPart(length(face - vec2(0.0, 0.03)) - 0.08, pixel));
        thing = shopOver(thing, vec3(0.05), shopPart(min(shopBar(face, vec2(0.0, 0.03), vec2(0.045 * one, 0.08), 0.004), shopBar(face, vec2(0.0, 0.03), vec2(-0.035, 0.04), 0.005)), pixel));
      }
      else {
        // a bicycle from its side: wheels, a frame, a saddle, bars
        vec2 back = vec2(-0.52, 0.34);
        vec2 front = vec2(0.52, 0.34);
        float wheel = min(abs(length(own - back) - 0.32), abs(length(own - front) - 0.32)) - 0.018;
        vec2 pedals = vec2(-0.08, 0.30);
        vec2 seat = vec2(-0.22, 0.80);
        vec2 head = vec2(0.36, 0.82);
        float frame_ = min(min(shopBar(own, back, pedals, 0.013), shopBar(own, back, seat, 0.011)), min(shopBar(own, pedals, seat, 0.016), shopBar(own, pedals, head, 0.018)));
        frame_ = min(frame_, min(shopBar(own, seat, head, 0.016), shopBar(own, head + vec2(-0.02, 0.10), front, 0.014)));
        thing = shopOver(thing, vec3(0.05), shopPart(wheel, pixel));
        thing = shopOver(thing, shopTint(one) * 1.5, shopPart(frame_, pixel));
        thing = shopOver(thing, vec3(0.12, 0.06, 0.03), shopPart(min(shopBox(own - vec2(-0.25, 0.88), vec2(0.13, 0.025)), shopBar(own, vec2(0.34, 0.95), vec2(0.20, 0.99), 0.016)), pixel));
      }
      return thing;
    }

    // a round table with a cloth, two chairs, and who sits there; y from the floor
    vec4 shopTable(vec2 at, float seed, float pixel) {
      float number = floor(at.x / 1.75);
      vec2 own = vec2(at.x - (number + 0.5) * 1.75, at.y);
      vec4 thing = vec4(0.0);
      for (int side = 0; side < 2; side++) {
        vec2 chair = vec2(side == 0 ? own.x + 0.62 : 0.62 - own.x, own.y);         // the table is at the right of it
        float who = chance(seed + 0.137 * number + 0.41 * float(side), 6.0);
        thing = shopOver(thing, vec3(0.12, 0.06, 0.03), shopPart(min(shopBox(chair - vec2(-0.19, 0.48), vec2(0.018, 0.46)), min(shopBox(chair - vec2(0.0, 0.45), vec2(0.2, 0.02)), shopBox(chair - vec2(0.18, 0.22), vec2(0.015, 0.22)))), pixel));
        if (who < 0.45) {
          float body = min(shopOval(chair - vec2(-0.03, 0.80), vec2(0.15, 0.33)), shopBar(chair, vec2(0.0, 0.92), vec2(0.30, 0.80), 0.045));
          thing = shopOver(thing, shopTint(fract(who * 7.0)) * (0.5 + 0.6 * chair.y), shopPart(body, pixel));
          thing = shopOver(thing, vec3(0.34, 0.21, 0.14), shopPart(shopOval(chair - vec2(0.02, 1.23), vec2(0.085, 0.11)), pixel));
          thing = shopOver(thing, vec3(0.10, 0.06, 0.04) * (1.0 + 4.0 * fract(who * 13.0)), shopPart(shopOval(chair - vec2(-0.02, 1.28), vec2(0.095, 0.09)), pixel));
        }
      }
      thing = shopOver(thing, vec3(0.10, 0.06, 0.04), shopPart(min(shopBox(own - vec2(0.0, 0.37), vec2(0.03, 0.37)), shopBox(own - vec2(0.0, 0.02), vec2(0.2, 0.02))), pixel));
      thing = shopOver(thing, vec3(0.62, 0.57, 0.48) * (0.85 + 0.15 * sin(own.x * 40.0)), shopPart(shopBox(own - vec2(0.0, 0.66), vec2(0.40, 0.10)), pixel));
      return shopOver(thing, vec3(0.30, 0.10, 0.06), shopPart(shopBox(own - vec2(0.12, 0.84), vec2(0.03, 0.09)), pixel));
    }

    // y of the lamps, metres from the lower side of the window; they hang 1.7 m apart, 1.5 m behind the glass
    float shopLampAt(vec2 size) { return 0.72 * size.y; }

    float shopLight(vec3 at, vec2 size) {
      vec3 away = vec3(1.7 * (fract(at.x / 1.7) - 0.5), at.y - shopLampAt(size), at.z - 1.5);
      return 0.10 + 1.0 / (dot(away, away) + 0.5);
    }

    void shopLayer(inout Shop shop, vec4 thing, vec3 at, vec2 size) {
      shop.lit = mix(shop.lit, thing.rgb * shopLight(at, size), thing.a);
      shop.byDay = mix(shop.byDay, thing.rgb * (0.01 + 0.26 * exp(-1.2 * at.z)), thing.a);
    }

    // p: metres from the lower left corner of the pane; way: to the right, up, inwards
    Shop shopBehind(vec2 p, vec2 size, vec3 way, float room, float window, float pixel) {
      int trade = int(room * 255.0 + 0.5) / ${Trade.shops};
      bool isDoor = size.x < 1.2;
      float ground = isDoor ? -0.1 : -0.55;
      vec2 slope = way.xy / way.z;
      bool hasShelves = trade <= ${Trade.Flowers.ordinal};
      Shop shop;

      // the back wall 3.6 m away, or the floor and the ceiling before it
      float edge = way.y > 0.0 ? size.y + 0.35 : ground;
      float back = min(3.6, (edge - p.y) / (abs(slope.y) < 1e-4 ? 1e-4 : slope.y));
      if (back < 0.0) back = 3.6;
      vec3 met = vec3(p + back * slope, back);
      float high = met.y - ground;
      float grown = 1.5 * pixel;
      vec4 wall = vec4(mix(vec3(0.42, 0.33, 0.22), vec3(0.24, 0.28, 0.22), step(0.6, chance(room, 2.0))), 1.0);
      if (back < 3.6) wall.rgb = way.y > 0.0 ? vec3(0.30, 0.28, 0.24) : vec3(0.20, 0.13, 0.08);
      else if (hasShelves) {
        float tall = trade == ${Trade.Flowers.ordinal} ? 0.68 : 0.44;
        float on = mod(high, tall);
        float place = mod(met.x, 1.9);
        wall.rgb = mix(0.35 * wall.rgb, vec3(0.20, 0.12, 0.07), max(shopPart(on - 0.03, grown), shopPart(abs(place - 0.03) - 0.03, grown)));
        vec4 goods = shopGoods(trade, vec2(met.x, on - 0.03), room + 0.219 * floor(high / tall), false, grown);
        wall.rgb = mix(wall.rgb, goods.rgb, goods.a * step(0.06, place) * step(0.03, on));
      }
      else {
        // panels of wood, and what hangs over them
        vec2 hung = vec2(mod(met.x, 0.9) - 0.45, high - 1.75);
        float own = chance(room + floor(met.x / 0.9), 3.0);
        if (high < 1.0) wall.rgb = vec3(0.17, 0.10, 0.06) * (1.0 - 0.4 * shopPart(abs(mod(met.x, 0.45) - 0.02) - 0.02, grown));
        if (trade == ${Trade.Clocks.ordinal}) {
          wall = shopOver(wall, vec3(0.18, 0.09, 0.04), shopPart(length(hung) - 0.16 - 0.1 * own, grown));
          wall = shopOver(wall, vec3(0.62, 0.58, 0.48), shopPart(length(hung) - 0.13 - 0.1 * own, grown));
          wall = shopOver(wall, vec3(0.05), shopPart(shopBar(hung, vec2(0.0), 0.14 * vec2(sin(9.0 * own), cos(9.0 * own)), 0.008), grown));
        }
        else if (trade == ${Trade.Bicycles.ordinal}) wall = shopOver(wall, vec3(0.05), shopPart(abs(length(hung) - 0.32) - 0.02, grown));
        else if (trade == ${Trade.Clothes.ordinal}) {
          float coat = floor(met.x / 0.11);
          vec3 cloth = mix(shopTint(chance(room + 0.17 * coat, 4.0)), vec3(0.22, 0.17, 0.13), clamp(8.0 * pixel, 0.0, 1.0));
          wall = shopOver(wall, cloth * (0.7 + 0.5 * abs(fract(met.x / 0.11) - 0.5)), shopPart(max(0.65 + 0.2 * chance(coat * 0.31, 5.0) - high, high - 1.6), grown));
        }
        else wall = shopOver(wall, own < 0.5 ? vec3(0.12, 0.10, 0.08) : vec3(0.35, 0.27, 0.15), shopPart(shopBox(hung, vec2(0.2 + 0.1 * own, 0.22)), grown));
      }
      shop.lit = wall.rgb * shopLight(met, size);
      shop.byDay = 0.01 * wall.rgb;

      if (trade == ${Trade.Cafe.ordinal}) {
        for (int row = 1; row >= 0; row--) {
          vec3 at = vec3(p + slope * (0.75 + 1.5 * float(row)), 0.75 + 1.5 * float(row));
          if (at.z < back) shopLayer(shop, shopTable(vec2(at.x + 0.7 * float(row), at.y - ground), room + float(row), grown), at, size);
        }
      }
      else if (trade != ${Trade.Bicycles.ordinal}) {
        // a counter with a bright top
        vec3 at = vec3(p + slope * 2.4, 2.4);
        float over = at.y - ground;
        vec3 wood = vec3(0.24, 0.14, 0.08) * (1.0 - 0.45 * shopPart(abs(mod(at.x, 0.6) - 0.02) - 0.02, grown));
        if (at.z < back) shopLayer(shop, vec4(mix(wood, vec3(0.45, 0.40, 0.32), smoothstep(0.94, 0.96, over)), shopPart(over - 1.0, grown)), at, size);
      }

      vec2 lamp = p + slope * 1.5;
      if (1.5 < back) {
        lamp = vec2(1.7 * (fract(lamp.x / 1.7) - 0.5), lamp.y - shopLampAt(size));
        shop.lit = mix(shop.lit, vec3(0.03), shopPart(max(abs(lamp.x) - 0.008, -lamp.y), grown));
        shop.lit = mix(shop.lit, vec3(8.0), shopPart(length(lamp) - 0.10, grown + 0.02));
      }

      if (!isDoor && trade != ${Trade.Cafe.ordinal}) {
        // the window has a floor of its own, 0.7 m deep, with things on it
        float deep = slope.y < 0.0 ? (0.08 - p.y) / slope.y : 9.0;
        vec3 at = vec3(p + slope * 0.4, 0.4);
        if (p.y < 0.08 || deep < 0.7) shopLayer(shop, vec4(0.42, 0.37, 0.29, 1.0), vec3(at.xy, clamp(deep, 0.0, 0.7)), size);
        float on = at.y - 0.08;
        vec4 thing;
        if (hasShelves) {
          // a glass board above the first row
          float tier = trade == ${Trade.Flowers.ordinal} ? 9.0 : step(0.42, on);
          float above = trade == ${Trade.Flowers.ordinal} ? on : on - 0.42 * tier;
          thing = tier < 1.5 || trade == ${Trade.Flowers.ordinal} ? shopGoods(trade, vec2(at.x + 0.1 * tier, above), room + window + tier, true, pixel) : vec4(0.0);
          if (trade != ${Trade.Flowers.ordinal}) thing = shopOver(thing, vec3(0.5), 0.7 * shopPart(abs(on - 0.415) - 0.006, pixel));
        }
        else thing = shopPiece(trade, vec2(at.x - 0.5 * size.x + (trade == ${Trade.Bicycles.ordinal} ? 1.15 : 0.0), on), room + window, pixel);
        thing.a *= step(0.0, on);
        shopLayer(shop, thing, at, size);
      }

      // half a curtain on a brass bar, or a blind that is down
      float fold = mix(0.85 + 0.15 * sin(p.x * 60.0), 0.85, clamp(15.0 * pixel, 0.0, 1.0));
      if (!isDoor && trade == ${Trade.Cafe.ordinal} && chance(room, 7.0) < 0.5) {
        float curtain = 0.88 * shopPart(p.y - 0.26 * size.y, pixel);
        shop.lit = mix(shop.lit, vec3(0.42, 0.37, 0.28) * fold, curtain);
        shop.byDay = mix(shop.byDay, vec3(0.42, 0.40, 0.35) * fold, curtain);
      }
      if (chance(window, 41.0) < 0.12) {
        float blind = shopPart(size.y * (0.75 * chance(window, 42.0) + 0.05) - p.y, pixel);
        shop.lit = mix(shop.lit, vec3(0.40, 0.33, 0.22), blind);
        shop.byDay = mix(shop.byDay, vec3(0.46, 0.42, 0.34), blind);
      }
      return shop;
    }"""
}
