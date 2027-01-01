package me.kright.prostor.region

/** Who may go along a street. */
enum StreetAccess derives CanEqual {
  case Everybody
  /** no cars of strangers */
  case FeetAlone
  case Nobody
}
