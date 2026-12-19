package com.openmausbot.companion.avatar

import com.openmausbot.companion.core.AvatarCrop
import com.openmausbot.companion.core.Bot
import com.openmausbot.companion.core.ModelSelection
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.rules.TemporaryFolder

/**
 * Issue #49 Tier 2-6 cache priority: memory -> disk -> network, with a disk
 * hit warming memory and skipping the fetcher entirely; failures leave no
 * disk entry; sign-out clears both; a fetch that raced sign-out is neither
 * cached nor written to disk. The network is only ever the injected fake
 * fetcher, and decode is injected so no Bitmap/Android runtime is needed.
 */
class AvatarImageStoreDiskTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val path = "/api/attachments/123e4567-e89b-12d3-a456-426614174000.webp"

    private fun disk(maxBytes: Long = 1_024): AvatarDiskCache =
        AvatarDiskCache(File(temp.root, "avatars"), maxBytes = maxBytes)

    private fun bot(avatarUrl: String? = path): Bot = Bot(
        id = "avatar-bot",
        threadId = "thread-avatar",
        name = "Scout",
        title = "",
        description = "",
        notifications = true,
        color = "green",
        unread = false,
        modelSelection = ModelSelection(instanceId = "local", model = "test"),
        createdAt = 0.0,
        avatarUrl = avatarUrl,
        avatarCrop = AvatarCrop.CIRCLE,
    )

    @Test
    fun `a cold store reads a previously fetched avatar from disk without the network`() = runBlocking {
        val cache = disk()
        var fetches = 0
        val first = AvatarImageStore(
            fetch = { fetches += 1; byteArrayOf(1, 2, 3) },
            decode = { null },
            disk = cache,
            ioDispatcher = Dispatchers.Unconfined,
        )
        assertContentEquals(byteArrayOf(1, 2, 3), first.bytesFor(bot()))
        assertEquals(1, fetches)
        assertEquals(1, cache.entryCount())

        // Process restart: fresh memory, same disk directory.
        val second = AvatarImageStore(
            fetch = { fetches += 1; byteArrayOf(9, 9) },
            decode = { null },
            disk = cache,
            ioDispatcher = Dispatchers.Unconfined,
        )
        assertContentEquals(byteArrayOf(1, 2, 3), second.bytesFor(bot()))
        assertEquals(1, fetches, "disk hit must not hit the fetcher")
        assertEquals(1, second.cachedEntryCount(), "a disk hit warms the memory cache")
        assertEquals(1, cache.entryCount(), "a disk hit is not rewritten")
    }

    @Test
    fun `memory is checked before disk so a live hit skips both disk and network`() = runBlocking {
        val cache = disk()
        var fetches = 0
        val store = AvatarImageStore(
            fetch = { fetches += 1; byteArrayOf(7, 7, 7) },
            decode = { null },
            disk = cache,
            ioDispatcher = Dispatchers.Unconfined,
        )
        store.bytesFor(bot())
        cache.clear() // pretend the disk file vanished
        assertContentEquals(byteArrayOf(7, 7, 7), store.bytesFor(bot()))
        assertEquals(1, fetches, "memory served the second call")
    }

    @Test
    fun `a disk hit feeds the bitmap decoder without a network fetch`() = runBlocking {
        val cache = disk()
        val bytes = byteArrayOf(4, 5, 6, 7)
        cache.write(path, bytes)
        var fetches = 0
        var decodes = 0
        val store = AvatarImageStore(
            fetch = { fetches += 1; error("network must not be called for a disk hit") },
            decode = { data ->
                decodes += 1
                assertEquals(bytes.size, data.size)
                DecodedAvatar.forTest(byteCost = data.size)
            },
            disk = cache,
            ioDispatcher = Dispatchers.Unconfined,
        )
        assertNull(store.bitmapFor(bot()), "forTest has no Android Bitmap")
        assertEquals(0, fetches)
        assertEquals(1, decodes)
        assertEquals(1, store.cachedBitmapCount())
        assertEquals(4, store.cachedBitmapByteCost())
    }

    @Test
    fun `a failed fetch writes nothing and the next attempt retries the network`() = runBlocking {
        val cache = disk()
        var fetches = 0
        val store = AvatarImageStore(
            fetch = {
                fetches += 1
                if (fetches == 1) null else byteArrayOf(4, 5)
            },
            decode = { null },
            disk = cache,
            ioDispatcher = Dispatchers.Unconfined,
        )
        assertNull(store.bytesFor(bot()))
        assertEquals(0, cache.entryCount(), "a null result must not be cached on disk")
        assertContentEquals(byteArrayOf(4, 5), store.bytesFor(bot()))
        assertEquals(2, fetches)
        assertEquals(1, cache.entryCount())
    }

    @Test
    fun `clear drops disk alongside memory so the next read refetches`() = runBlocking {
        val cache = disk()
        var fetches = 0
        val store = AvatarImageStore(
            fetch = { fetches += 1; byteArrayOf(fetches.toByte()) },
            decode = { null },
            disk = cache,
            ioDispatcher = Dispatchers.Unconfined,
        )
        assertContentEquals(byteArrayOf(1), store.bytesFor(bot()))
        assertEquals(1, cache.entryCount())

        store.clear()
        assertEquals(0, store.cachedEntryCount())
        assertEquals(0, cache.entryCount(), "sign-out clears the disk cache")
        assertEquals(0L, cache.totalBytes())

        assertContentEquals(byteArrayOf(2), store.bytesFor(bot()))
        assertEquals(2, fetches)
        assertEquals(1, cache.entryCount())
    }

    @Test
    fun `clearBlocking drops disk too`() = runBlocking {
        val cache = disk()
        val store = AvatarImageStore(
            fetch = { byteArrayOf(8, 8) },
            decode = { null },
            disk = cache,
            ioDispatcher = Dispatchers.Unconfined,
        )
        store.bytesFor(bot())
        assertEquals(1, cache.entryCount())
        store.clearBlocking()
        assertEquals(0, store.cachedEntryCount())
        assertEquals(0, cache.entryCount())
    }

    @Test
    fun `a fetch that raced sign-out is discarded and never persisted`() = runBlocking {
        val cache = disk()
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val store = AvatarImageStore(
            fetch = {
                entered.complete(Unit)
                release.await()
                byteArrayOf(1, 2, 3)
            },
            decode = { null },
            disk = cache,
            ioDispatcher = Dispatchers.Unconfined,
        )
        val pending = launch {
            assertNull(store.bytesFor(bot()), "stale leader result must not reach callers")
        }
        entered.await()
        store.clear()
        release.complete(Unit)
        pending.join()
        assertEquals(0, store.cachedEntryCount())
        assertEquals(0, cache.entryCount(), "stale bytes must not repopulate disk")
        assertTrue(cache.totalBytes() == 0L)
    }
}
