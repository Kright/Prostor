package me.kright.prostor.loading

/** What another grain of a [[LeveledModel]] costs.
 *
 * @param comes has to fit beside all that is there
 * @param goes  is free once the frames that draw it are done */
final case class LevelCost(comes: SceneSize, goes: SceneSize) derives CanEqual
