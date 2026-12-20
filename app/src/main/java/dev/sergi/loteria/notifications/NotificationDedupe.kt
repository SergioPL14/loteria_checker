package dev.sergi.loteria.notifications

import java.util.concurrent.ConcurrentHashMap

/**
 * Namespaced notification dedupe. Every simulated run uses scope
 * `SIM_<runId>`, so resetting or claiming simulation keys can never consume or
 * clear live-draw keys under [DedupeScopes.LIVE].
 */
interface NotificationDedupe {
    fun resetScope(scope: String)

    /** Returns `true` exactly once for a given `(scope, key)` pair. */
    fun claim(scope: String, key: String): Boolean

    fun isClaimed(scope: String, key: String): Boolean
}

object DedupeScopes {
    const val LIVE = "LIVE"

    fun simulation(runId: String): String {
        require(runId.isNotBlank()) { "runId must not be blank" }
        return "SIM_$runId"
    }
}

/** Thread-safe in-memory dedupe for JVM tests and M3 simulation runs. */
class InMemoryNotificationDedupe : NotificationDedupe {
    private val scopes = ConcurrentHashMap<String, MutableSet<String>>()

    private fun keysFor(scope: String): MutableSet<String> =
        scopes.computeIfAbsent(scope) { ConcurrentHashMap.newKeySet() }

    override fun resetScope(scope: String) {
        scopes.remove(scope)
    }

    override fun claim(scope: String, key: String): Boolean = keysFor(scope).add(key)

    override fun isClaimed(scope: String, key: String): Boolean =
        scopes[scope]?.contains(key) == true
}
