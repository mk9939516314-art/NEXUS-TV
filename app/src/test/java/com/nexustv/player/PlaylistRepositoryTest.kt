package com.nexustv.player

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.nexustv.player.data.db.AppDatabase
import com.nexustv.player.data.db.ChannelIds
import com.nexustv.player.data.repository.ChannelRepository
import com.nexustv.player.data.repository.PlaylistRepository
import com.nexustv.player.data.repository.RefreshResult
import com.nexustv.player.data.settings.SettingKeys
import com.nexustv.player.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaylistRepositoryTest {
    private lateinit var server: MockWebServer
    private lateinit var db: AppDatabase
    private lateinit var settings: SettingsRepository
    private lateinit var repo: PlaylistRepository

    private val v1 = "#EXTM3U\n#EXTINF:-1 tvg-id=\"a.us\" group-title=\"News\",Alpha\nhttp://s/a\n#EXTINF:-1,Beta\nhttp://s/b\n"
    private val v2 = v1 + "#EXTINF:-1,Gamma\nhttp://s/c\n"

    @Before fun setUp() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java).allowMainThreadQueries().build()
        settings = SettingsRepository(ctx)
        server = MockWebServer().also { it.start() }
        runBlocking {
            settings.reset()
            settings.set(SettingKeys.PLAYLIST_URL, server.url("/list.m3u").toString())
        }
        val client = OkHttpClient.Builder().retryOnConnectionFailure(false).readTimeout(5, TimeUnit.SECONDS).build()
        repo = PlaylistRepository(client, db.channelDao(), settings)
    }

    @After fun tearDown() { server.shutdown(); db.close() }

    @Test fun refreshStoresParsedChannels() = runBlocking {
        server.enqueue(MockResponse().setBody(v1))
        val r = repo.refresh(force = true)
        assertTrue(r is RefreshResult.Success)
        assertEquals(2, db.channelDao().count())
        assertEquals("US", db.channelDao().getAll().first { it.name == "Alpha" }.countryCode)
        assertTrue(settings.current().lastSuccessAt > 0)
    }

    @Test fun userStateSurvivesARefresh() = runBlocking {
        server.enqueue(MockResponse().setBody(v1))
        repo.refresh(true)
        val id = ChannelIds.forUrl("http://s/a")
        ChannelRepository(db.channelDao(), CoroutineScope(Dispatchers.Unconfined)).toggleFavourite(id)
        db.channelDao().markWatched(id, 1234L)

        server.enqueue(MockResponse().setBody(v2))
        repo.refresh(true)
        val row = db.channelDao().getById(id)!!
        assertEquals(3, db.channelDao().count())
        assertTrue(row.isFavourite)
        assertEquals(1234L, row.lastWatchedAt)
    }

    @Test fun favouriteTogglesBothWays() = runBlocking {
        server.enqueue(MockResponse().setBody(v1))
        repo.refresh(true)
        val id = ChannelIds.forUrl("http://s/b")
        val channels = ChannelRepository(db.channelDao(), CoroutineScope(Dispatchers.Unconfined))
        channels.toggleFavourite(id)
        assertTrue(db.channelDao().getById(id)!!.isFavourite)
        channels.toggleFavourite(id)
        assertEquals(false, db.channelDao().getById(id)!!.isFavourite)
    }

    @Test fun cachedChannelsSurviveServerErrors() = runBlocking {
        server.enqueue(MockResponse().setBody(v1))
        repo.refresh(true)
        server.enqueue(MockResponse().setResponseCode(503))
        assertEquals(RefreshResult.Http(503), repo.refresh(true))
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AT_START))
        assertTrue(repo.refresh(true) is RefreshResult.Failure)
        assertEquals(2, db.channelDao().count())
        assertTrue(settings.current().lastStatusIsError)
    }

    @Test fun emptyPlaylistKeepsTheCache() = runBlocking {
        server.enqueue(MockResponse().setBody(v1))
        repo.refresh(true)
        server.enqueue(MockResponse().setBody("#EXTM3U\n"))
        assertEquals(RefreshResult.Empty, repo.refresh(true))
        assertEquals(2, db.channelDao().count())
    }

    @Test fun invalidUrlIsReported() = runBlocking {
        settings.set(SettingKeys.PLAYLIST_URL, "not a url")
        assertTrue(repo.refresh(true) is RefreshResult.Invalid)
    }

    @Test fun bootstrapDownloadsWhenTheDatabaseIsEmpty() = runBlocking {
        server.enqueue(MockResponse().setBody(v1))
        repo.bootstrap()
        assertEquals(2, db.channelDao().count())
    }
}
