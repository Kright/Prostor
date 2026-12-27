// gives: struct LampsHere; LampsHere lampsHere(LampList list, int grid, vec3 place); int lampOf(LampsHere here, int i)
// takes: light_numbers
// the lamps of a cell: how many, and where their numbers are
struct LampsHere { intAt cells; int first; int count; };

// all lamps that may shine into a place, by the near part of a LampGrid or by the cube of all; grid: 0 of lamps that stand, 1 of those that move
LampsHere lampsHere(LampList list, int grid, vec3 place) {
  if ((list.grids >> grid & 1) == 0) return LampsHere(intAt(list.lamps), 0, 0);

  LampGridRowAt both = grid == 0 ? list.still : list.moving;
  LampCellsRow cube = both.at[0].near;
  vec3 at = (place - cube.from) * cube.perMetre;
  if (!(all(greaterThanEqual(at, vec3(0.0))) && all(lessThan(at, vec3(4 * cube.wide, 4 * cube.high, 4 * cube.wide))))) {
    cube = both.at[0].whole;
    at = (place - cube.from) * cube.perMetre;
    if (!(all(greaterThanEqual(at, vec3(0.0))) && all(lessThan(at, vec3(4 * cube.wide, 4 * cube.high, 4 * cube.wide))))) return LampsHere(cube.cells, 0, 0);
  }

  ivec3 whole = ivec3(at);
  ivec3 block = whole >> 2;
  ivec3 inner = whole & 3;
  int cell = cube.cells.at[(((block.y * cube.wide + block.z) * cube.wide + block.x) * 4 + inner.y) * 16 + inner.z * 4 + inner.x];
  while (cell < 0) {
    at = 4.0 * (at - vec3(whole));
    whole = ivec3(at);
    cell = cube.cells.at[(whole.y * 4 + whole.z) * 4 + whole.x - cell];
  }
  int first = cell & (1 << lampPlaceBits) - 1;
  int count = cell >> lampPlaceBits;
  return LampsHere(cube.cells, first, count < longLampList ? count : cube.cells.at[first - 1]);
}

// a number in LampList.lamps
int lampOf(LampsHere here, int i) { return here.cells.at[here.first + i]; }
