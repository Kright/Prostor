package me.kright.prostor.examples.town

/** What a shop has in its windows: `ShopWindow` draws each. */
enum Trade derives CanEqual {
  case Bread, Books, Bottles, Flowers, Clothes, Clocks, Bicycles, Cafe

  /** for `Mason`: the number of a room, which tells the trade too
   *
   * @param shop any number, by which shops of one trade differ */
  def room(shop: Int): Int = ordinal * Trade.shops + Math.floorMod(shop, Trade.shops)
}


object Trade {
  given CanEqual[Trade | Null, Trade | Null] = CanEqual.derived

  /** of one trade that are told apart */
  val shops: Int = 256 / Trade.values.length
}
