package hr.thestala.jukebox

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import hr.thestala.jukebox.core.lyrics.LyricsRepo
import hr.thestala.jukebox.core.radio.RadioBrowser
import hr.thestala.jukebox.core.yt.InnerTube
import hr.thestala.jukebox.core.yt.YtMusic
import hr.thestala.jukebox.data.Repo
import hr.thestala.jukebox.data.Store
import hr.thestala.jukebox.player.LyricsService
import hr.thestala.jukebox.player.PlaybackManager
import hr.thestala.jukebox.remote.DisplayServer
import hr.thestala.jukebox.system.BtAmp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

class JukeboxApp : Application(), ImageLoaderFactory {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .okHttpClient { container.http }
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.20).build() }
        .diskCache { DiskCache.Builder().directory(File(cacheDir, "images")).maxSizeBytes(200L * 1024 * 1024).build() }
        .crossfade(true)
        .respectCacheHeaders(false)
        .build()
}

class AppContainer(app: Application) {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .cache(Cache(File(app.cacheDir, "http"), 30L * 1024 * 1024))
        .retryOnConnectionFailure(true)
        .build()

    val store = Store(File(app.filesDir, "data"), appScope)
    val innerTube = InnerTube(http, gl = store.settings.value.chartCountry.takeIf { it.length == 2 && it != "ZZ" } ?: "HR")
    val yt = YtMusic(innerTube)
    val radioApi = RadioBrowser(http)
    val repo = Repo(yt, radioApi, store)
    val player = PlaybackManager(app, appScope, yt, radioApi, store)
    val bt = BtAmp(app, appScope, store, player).also { it.start() }
    val lyrics = LyricsRepo(http, yt)
    val lyricsSvc = LyricsService(appScope, player, lyrics, store)
    /** Tablet (Jukebox Ekran) na istoj mreži prikazuje što svira. */
    val display = DisplayServer(app, appScope, player, lyricsSvc, store).also { it.bind() }
}
