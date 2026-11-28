package io.github.lofxf.xhstv

import io.github.lofxf.tvsource.xhs.XhsApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.math.BigInteger
import kotlin.random.Random

/** Home channels (web homefeed categories). Only video notes are shown. */
val CHANNELS = listOf(
    "homefeed_recommend" to "推荐",
    "homefeed.movie_and_tv_v3" to "影视",
    "homefeed.food_v3" to "美食",
    "homefeed.travel_v3" to "旅行",
    "homefeed.gaming_v3" to "游戏",
    "homefeed.fitness_v3" to "运动健身",
    "homefeed.fashion_v3" to "穿搭",
    "homefeed.cosmetics_v3" to "美妆",
    "homefeed.career_v3" to "职场",
    "homefeed.love_v3" to "情感",
    "homefeed.household_product_v3" to "家居",
)

/** A paged list of video notes shared between the grid and the player (up/down = prev/next). */
abstract class FeedSource {
    val items: MutableList<XhsApi.Note> = mutableListOf()
    @Volatile
    var hasMore = true
        protected set
    private val mutex = Mutex()

    /** Loads at least a screenful of new videos (or until the end). Returns how many were added. */
    suspend fun loadMore(): Int {
        return mutex.withLock { loadLocked() }
    }

    private suspend fun loadLocked(): Int {
        if (!hasMore) return 0
        val before = items.size
        var tries = 0
        while (hasMore && items.size - before < MIN_BATCH && tries < 4) {
            tries++
            val notes = withContext(Dispatchers.IO) { fetch() }
            for (n in notes) {
                if (accept(n) && items.none { it.id == n.id }) items.add(n)
            }
        }
        return items.size - before
    }

    protected open fun accept(note: XhsApi.Note): Boolean = note.isVideo()

    /** Blocking page fetch; updates [hasMore]. */
    protected abstract fun fetch(): List<XhsApi.Note>

    companion object {
        const val MIN_BATCH = 15
    }
}

class HomeFeed(private val category: String) : FeedSource() {
    private var cursor = ""
    private var noteIndex = 0

    override fun fetch(): List<XhsApi.Note> {
        val page = XhsTvApp.api.homefeed(category, cursor, noteIndex)
        cursor = page.cursor ?: ""
        noteIndex += page.rawCount
        hasMore = page.hasMore
        return page.notes
    }
}

class SearchFeed(private val keyword: String) : FeedSource() {
    private var page = 1
    private val searchId: String = BigInteger.valueOf(System.currentTimeMillis()).shiftLeft(64)
        .add(BigInteger.valueOf(Random.nextLong(0, Int.MAX_VALUE.toLong()))).toString(36)

    // Search already asks for video notes; some items come without a type.
    override fun accept(note: XhsApi.Note): Boolean = note.isVideo() || note.type.isNullOrEmpty()

    override fun fetch(): List<XhsApi.Note> {
        val result = XhsTvApp.api.search(keyword, page, searchId)
        page++
        hasMore = result.hasMore
        return result.notes
    }
}

/** The list the player navigates through. */
object Playlist {
    var source: FeedSource? = null
}
