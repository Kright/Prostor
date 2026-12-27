package me.kright.prostor.bench.world

/** What is taken at a moment.
 *
 * @param driverBytes of the memory of the card by this process, with what the driver needs itself
 * @param cardBytes   of it given to buffers and images
 * @param besideBytes given to buffers and images in the memory of the computer: staging, and whatever found no room on the card, which nobody is told
 * @param roomBytes   that the driver lets this process take of the card now: less when others take it
 * @param others      the share of all processors that other processes take */
final case class MemorySample(timeNs: Long, driverBytes: Long, cardBytes: Long, besideBytes: Long, roomBytes: Long, others: Double) derives CanEqual
