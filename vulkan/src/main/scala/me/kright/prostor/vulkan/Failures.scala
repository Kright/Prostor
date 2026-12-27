package me.kright.prostor.vulkan

/** Of steps that are all taken whatever one of them throws: the first error, the later ones suppressed in it. Null for none. */
private[vulkan] def joined(first: Throwable | Null, next: Throwable | Null): Throwable | Null = {
  if (first == null) next
  else {
    if (next != null && (next ne first)) first.addSuppressed(next)
    first
  }
}
