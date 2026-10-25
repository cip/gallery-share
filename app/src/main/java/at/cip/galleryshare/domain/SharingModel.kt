package at.cip.galleryshare.domain

/** The model uses opaque gallery URI identifiers; filesystem paths must not be assumed. */
data class SelectionSession(val photoIds: List<String>) {
    companion object {
        fun from(photoIds: List<String>): SelectionSession =
            SelectionSession(photoIds.filter { it.startsWith("content://") }.distinct())
    }
}

enum class Match { FOUND, MISSING, AMBIGUOUS }
enum class Stage { SELECTED, CHECKING, NEEDS_SYNC, READY, COPYING, VERIFYING, PUBLISHING, SHARED, FAILED, CANCELLED }

data class SharingState(
    val selected: Set<String>,
    val stage: Stage = Stage.SELECTED,
    val matches: Map<String, Match> = emptyMap(),
    val copied: Set<String> = emptySet(),
    val verified: Set<String> = emptySet(),
    val link: String? = null
)

sealed interface Event {
    data object Check : Event
    data class Checked(val results: Map<String, Match>) : Event
    data object Retry : Event
    data class Copied(val photoId: String) : Event
    data class Verified(val photoId: String) : Event
    data class Published(val link: String) : Event
    data object Fail : Event
    data object Cancel : Event
}

/** Reference state machine; production orchestration must use this reducer, not copy its logic. */
object SharingReducer {
    fun step(state: SharingState, event: Event): SharingState = when (event) {
        Event.Check, Event.Retry -> {
            if (state.stage in setOf(Stage.SELECTED, Stage.NEEDS_SYNC, Stage.FAILED))
                state.copy(stage = Stage.CHECKING, copied = emptySet(), verified = emptySet(), link = null)
            else state
        }
        is Event.Checked -> if (state.stage == Stage.CHECKING && event.results.keys == state.selected) {
            state.copy(
                matches = event.results,
                stage = if (event.results.values.all { it == Match.FOUND } && state.selected.isNotEmpty())
                    Stage.READY else Stage.NEEDS_SYNC
            )
        } else state
        is Event.Copied -> if ((state.stage == Stage.READY || state.stage == Stage.COPYING) &&
            event.photoId in state.selected && state.matches[event.photoId] == Match.FOUND) {
            val updated = state.copied + event.photoId
            state.copy(stage = if (updated == state.selected) Stage.VERIFYING else Stage.COPYING, copied = updated)
        } else state
        is Event.Verified -> if (state.stage == Stage.VERIFYING && event.photoId in state.copied) {
            val verified = state.verified + event.photoId
            state.copy(stage = if (verified == state.selected) Stage.PUBLISHING else Stage.VERIFYING, verified = verified)
        } else state
        is Event.Published -> if (state.stage == Stage.PUBLISHING && event.link.startsWith("https://"))
            state.copy(stage = Stage.SHARED, link = event.link)
        else state
        Event.Fail -> if (state.stage != Stage.SHARED) state.copy(stage = Stage.FAILED) else state
        Event.Cancel -> if (state.stage != Stage.SHARED) state.copy(stage = Stage.CANCELLED) else state
    }
}

/** Separate capability object intentionally lacks any source write methods. */
interface SourcePhotoStore {
    fun lookup(photoId: String): Match
}
interface DisposableShareStore {
    fun createShareFolder(): String
    fun copyFromSource(sourceId: String, destinationFolder: String)
    fun verifyCopied(sourceId: String, destinationFolder: String): Boolean
    fun publish(destinationFolder: String): String
    fun removeAppOwnedShare(destinationFolder: String)
}