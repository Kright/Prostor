package me.kright.prostor.osm

import java.util.Locale
import scala.collection.concurrent.TrieMap
import scala.collection.immutable.ArraySeq

/** How people write a country, by the tables of Java: a runtime without its module `jdk.localedata` knows English alone. */
private[osm] object LandNames {
  private val languages = ArraySeq("en", "de", "es", "fr", "it", "pt", "pl", "nl", "tr", "sv", "hu", "ru", "uk")
  /** which the tables do not have */
  private val short = Map("GB" -> ArraySeq("UK"), "US" -> ArraySeq("USA", "США"), "PS" -> ArraySeq("Palestine", "Палестина"))
  private val known = TrieMap.empty[String, ArraySeq[String]]

  /** @param country two letters of ISO 3166 */
  def english(country: String): String = Locale.of("", country).nn.getDisplayCountry(Locale.ENGLISH).nn

  /** as [[PlainName]] has them: its code, names */
  def plain(country: String): ArraySeq[String] = known.getOrElseUpdate(country, {
    val land = Locale.of("", country).nn
    val names = languages.map(language => land.getDisplayCountry(Locale.of(language)).nn)
    ((country +: short.getOrElse(country, ArraySeq.empty[String])) ++ names).map(PlainName.of).distinct
  })
}
