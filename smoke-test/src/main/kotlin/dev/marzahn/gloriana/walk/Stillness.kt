package dev.marzahn.gloriana.walk

import android.os.SystemClock

private const val STILL_AFTER_MILLIS = 500L

internal class Stillness<T : Any> {
  private var lastPlace: T? = null
  private var arrivedAtMillis = 0L

  fun holdsAt(place: T?): Boolean {
    val now = SystemClock.uptimeMillis()
    if (place != lastPlace) {
      lastPlace = place
      arrivedAtMillis = now
    }
    return place != null && now - arrivedAtMillis >= STILL_AFTER_MILLIS
  }
}
