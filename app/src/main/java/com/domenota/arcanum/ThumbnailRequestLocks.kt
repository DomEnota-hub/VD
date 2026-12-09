package com.domenota.arcanum

import kotlinx.coroutines.sync.Mutex

/** Bounded key gates acquired before a decoder permit: identical requests cannot
 * occupy concurrent decoder slots. Collisions only serialize unrelated misses.
 * No detached jobs or additional bitmap ownership. */
internal class ThumbnailRequestLocks {
    private val gates = Array(64) { Mutex() }
    fun forKey(key: String): Mutex = gates[Math.floorMod(key.hashCode(), gates.size)]
}
