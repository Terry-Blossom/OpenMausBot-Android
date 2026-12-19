package com.openmausbot.companion.ui

import androidx.compose.foundation.lazy.LazyListState

/**
 * Scrolls the transcript to the end of its last item. The offset past the end
 * makes LazyList clamp to the true bottom, bottom content padding included; a
 * plain scroll to the last index would stop with a tall last message's top at
 * the top of the viewport.
 */
internal suspend fun LazyListState.animateScrollToBottom(itemCount: Int) {
    val index = ScrollFollowPolicy.bottomItemIndex(itemCount) ?: return
    animateScrollToItem(index, ScrollFollowPolicy.BOTTOM_SCROLL_OFFSET)
}

/** Instant counterpart of [animateScrollToBottom], for opening and streaming follow. */
internal suspend fun LazyListState.scrollToBottom(itemCount: Int) {
    val index = ScrollFollowPolicy.bottomItemIndex(itemCount) ?: return
    scrollToItem(index, ScrollFollowPolicy.BOTTOM_SCROLL_OFFSET)
}
