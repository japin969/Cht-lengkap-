package com.jayra.app.model

/**
 * Pure logic helpers for chat features. Kept free of Android/Firebase classes
 * so every rule can be verified with plain JVM unit tests.
 */
object StarLogic {
    /** Returns the new starred id set and whether the message is now starred. */
    fun toggle(current: Set<String>, messageId: String): Pair<Set<String>, Boolean> {
        if (messageId.isBlank()) return current to false
        val nowStarred = messageId !in current
        val next = if (nowStarred) current + messageId else current - messageId
        return next to nowStarred
    }

    /** Groups per-user star docs (`chatId`, `messageId`) into chatId -> message ids. */
    fun group(entries: List<Pair<String, String>>): Map<String, Set<String>> {
        val result = mutableMapOf<String, MutableSet<String>>()
        entries.forEach { (chatId, messageId) ->
            if (chatId.isNotBlank() && messageId.isNotBlank()) {
                result.getOrPut(chatId) { mutableSetOf() }.add(messageId)
            }
        }
        return result.mapValues { it.value.toSet() }
    }
}

object PinLogic {
    const val MAX_PINS = 4

    fun activePins(messages: List<Message>, now: Long): List<Message> =
        messages.filter { it.isPinActive(now) }.sortedBy { it.pinnedAt }

    /** Cycles pin 1 -> 2 -> ... -> 1; returns 0 for empty list. */
    fun nextIndex(currentIndex: Int, size: Int): Int {
        if (size <= 1) return 0
        val safeCurrent = currentIndex.coerceIn(0, size - 1)
        return (safeCurrent + 1) % size
    }

    fun canPinAnother(activeCount: Int): Boolean = activeCount < MAX_PINS
}

enum class DeleteScope { FOR_ME, FOR_EVERYONE }

object DeleteLogic {
    /** Only the sender may delete for everyone. */
    fun options(isSender: Boolean): List<DeleteScope> =
        if (isSender) listOf(DeleteScope.FOR_ME, DeleteScope.FOR_EVERYONE)
        else listOf(DeleteScope.FOR_ME)

    /**
     * A message is hidden for a user when it was deleted for everyone, or when
     * that user's uid is marked in the per-user `deletedFor` map.
     */
    fun shouldHideForUser(
        deletedForEveryone: Boolean,
        deletedFor: Map<String, Boolean>,
        uid: String
    ): Boolean {
        if (deletedForEveryone) return true
        if (uid.isBlank()) return false
        return deletedFor[uid] == true
    }

    /** Parses a raw Firestore `deletedFor` map defensively. */
    fun parseDeletedFor(raw: Any?): Map<String, Boolean> {
        val map = raw as? Map<*, *> ?: return emptyMap()
        return map.entries.mapNotNull { (k, v) ->
            val key = k as? String ?: return@mapNotNull null
            val flag = v as? Boolean ?: return@mapNotNull null
            if (key.isNotBlank()) key to flag else null
        }.toMap()
    }

    /** Returns the map to write for hiding/restoring a message for one uid. */
    fun withDeletedFor(current: Map<String, Boolean>, uid: String, hidden: Boolean): Map<String, Boolean> {
        if (uid.isBlank()) return current
        return if (hidden) current + (uid to true) else current - uid
    }
}

object DisplayNameLogic {
    /** Remembered profile name wins over stale copies embedded in chat docs. */
    fun resolveChatName(
        cachedProfileName: String?,
        participantProfileName: String?,
        participantUsername: String?,
        existingName: String?
    ): String {
        val candidates = listOf(
            cachedProfileName,
            participantProfileName,
            participantUsername,
            existingName
        )
        return candidates.firstOrNull { !it.isNullOrBlank() }?.trim().orEmpty()
    }
}
