package me.kright.prostor.engine

import java.io.IOException
import java.nio.charset.CharacterCodingException
import java.nio.file.{Files, Path, StandardCopyOption}

/** The settings of a player from one run of a program to the next. The file has only what differs from `usual`, so what the player has not touched goes with the program when that is changed.
 * Nothing that is wrong with it stops a program: [[refusal]] tells.
 *
 * @param usual those of the program, and of a player who has told nothing */
final class SettingsFile(val file: Path, val usual: AppSettings = AppSettings()) {
  private var problem: String | Null = null
  private var isSpoiled = false
  private var kept = read()

  /** what is in the file, for `startWith = _.nearest(file.saved)` */
  def saved: AppSettings = kept

  /** why it could not be read or written last, in words for a player; null if it could */
  def refusal: String | Null = problem

  /** At once, if they are other than [[saved]]. A file that could not be understood is kept beside, `….bad`. */
  def save(settings: AppSettings): Unit = if (settings != kept) {
    kept = settings
    try {
      Files.createDirectories(file.toAbsolutePath.getParent)
      if (isSpoiled) Files.move(file, beside("bad"), StandardCopyOption.REPLACE_EXISTING)
      isSpoiled = false
      // a program that is ended meanwhile leaves the file as it was
      Files.writeString(beside("new"), settings.textBeside(usual))
      Files.move(beside("new"), file, StandardCopyOption.REPLACE_EXISTING)
      problem = null
    } catch { case e: IOException => problem = s"the settings are not kept: $e" }
  }

  private def read(): AppSettings = {
    if (!Files.exists(file)) return usual

    try usual.changedBy(Files.readString(file)) catch {
      case e: (IllegalArgumentException | CharacterCodingException) =>
        isSpoiled = true
        problem = s"$file is not understood, the usual settings are taken: ${e.getMessage}"
        usual
      case e: IOException =>
        problem = s"the settings are not read: $e"
        usual
    }
  }

  private def beside(ending: String): Path = file.resolveSibling(s"${file.getFileName}.$ending")
}
