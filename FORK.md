# What this fork changes

Our code lives in `fork/<name>/` (module `:fork-<name>`). Every changed upstream line is marked `// fork` and listed here.

| File | Change |
|---|---|
| `settings.gradle.kts` | Includes every module in `fork/` |
| core/service/ktorExt/.../CurlLoggerPlugin.kt, core/service/spotify/.../SpotifyClient.kt, core/service/kotlinYtmusicScraper/.../Ytmusic.kt, core/media/media3/.../Media3ServiceModule.kt | Requests are logged without sign-ins and bodies |
| `composeApp/src/commonMain/composeResources/values/strings.xml` | Names of the new lyrics sources, offset labels, Duet sides |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/component/LyricText.kt` | A duet line stands on its singer's side |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/component/LyricsView.kt` | Duet sides; reads all lyrics offsets together |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/component/LyricsOffsetControl.kt` | The bar names what its offset belongs to; the floating control uses `LyricsOffsetsBar` |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/component/FullscreenLyricsContent.kt` | Offset value and setter no longer passed to the offset control (lines removed) |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/component/LyricsSourcesSheet.kt` | Names of Musixmatch and PaxSenix |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/home/SettingScreen.kt` | Settings > Lyrics > Duet sides |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/player/NowPlayingScreen.kt` | `onLyricsOffsetChange` removed |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/player/content/NowPlayingContentState.kt` | `onLyricsOffsetChange` removed |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/player/content/NowPlayingContentSpotify.kt` | `LyricsOffsetsBar`; names of the new sources |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/player/content/NowPlayingExpressiveCards.kt` | `LyricsOffsetsBar`; names of the new sources |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/player/content/applemusic/AppleMusicLyricsView.kt` | Offset value and setter no longer passed; names of the new sources |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/viewModel/SettingsViewModel.kt` | Duet sides |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/viewModel/SharedViewModel.kt` | New sources; `getLyricsOffsetMs` is all offsets together, `setLyricsOffsetMs` removed |
| `composeApp/src/iosMain/kotlin/com/maxrave/simpmusic/expect/ui/MediaPlayerView.ios.kt` | All lyrics offsets together |
| `composeApp/src/jvmMain/kotlin/com/maxrave/simpmusic/ui/mini_player/MiniPlayerLayout.kt` | All lyrics offsets together |
| core/domain/.../data/model/lyrics/LyricsSource.kt (and its test) | Musixmatch and PaxSenix, off at first |
| `core/domain/.../data/model/metadata/Line.kt` | `side` of a duet line |
| core/domain/.../manager/DataStoreManager.kt, core/data/.../dataStore/DataStoreManagerImpl.kt | Duet sides |
| `core/data/.../db/MusicDatabase.kt` | Version 36: tables `lyrics_song_offset` and `lyrics_output_offset` |
| `core/data/.../di/RepositoryModule.kt` | `LyricsOffsetRepository` |
| `core/data/.../mapping/Mapping.kt` | Word timing check; carries `side` |
| `core/data/.../repository/LyricsCanvasRepositoryImpl.kt` | Asks the new sources |
| core/media/media-jvm-ui/.../MediaPlayerView.kt, core/media/media3-ui/.../MediaPlayerView.kt | All lyrics offsets together |
| core/service/lyricsService/.../LyricsSourceSearch.kt, SimpMusicLyrics.kt, SimpMusicLyricsClient.kt | Musixmatch and PaxSenix |
| core/service/lyricsService/.../domain/Lyrics.kt, parser/LrcTextParser.kt | Reads who sings a line (`v1:` marks, TTML agents) |
| `core/service/lyricsService/.../parser/TimedPieces.kt` | `isWrittenWithoutSpaces` is internal |
| `androidApp/proguard-rules.pro`, `composeApp/proguard-desktop-rules.pro` | Keep InnerTubeX and its JavaScript engine |
| `core/service/kotlinYtmusicScraper/build.gradle.kts` | Android and JVM use `:fork-resolver` |
| `core/service/kotlinYtmusicScraper/.../YouTube.kt` | `player()` takes a `ForkAsk`, asks our resolver before `newPipePlayer`, and once more if everything failed |
| `core/service/kotlinYtmusicScraper/.../Extractor.android.kt`, `Extractor.jvm.kt` | Set our resolver; leave out an extractor whose link just failed for the song |
| `core/data/.../StreamRepositoryImpl.kt` | `getStream` passes the `ForkAsk` for audio |
| `core/data/.../MediaServiceHandlerImpl.kt`, `JvmMediaPlayerHandlerImpl.kt` | A song nothing can play is skipped (three in a row at most) instead of pausing; without a connection it still pauses |
| `core/media/media3/.../CrossfadeExoPlayerAdapter.kt` | Retries go through `ForkRecovery` and ask another way; lost connections are retried too |
| `core/media/media-jvm/.../MpvPlayerAdapter.kt` | The same, and it keeps the position, no longer reuses a link marked expired, and retries a song that was cut off |
| `androidApp/src/debug/AndroidManifest.xml` | New: the Automix phone test's receiver, debug builds only |
| `core/media/media3/build.gradle.kts` | Uses `:fork-automix` |
| `core/media/media3/.../di/Media3ServiceModule.kt` | A debug build's test songs come from the app's files |
| `core/media/media3/.../exoplayer/CrossfadeExoPlayerAdapter.kt` | Automix: a processor and sink per player, the mix in place of the Auto crossfade, pause and speed during a mix, the test queue |
| `composeApp/build.gradle.kts` | Uses `:fork-canvas`, and `:media-jvm` on desktop (reads a loop's frames) |
| `composeApp/.../values/strings.xml` | Canvas and best part strings, at the end |
| `di/ViewModelModule.kt` | Includes `canvasModule` |
| `viewModel/SharedViewModel.kt` | The canvas lookup moved to `fork/canvas/SongCanvas.kt`; starts and stops it and the best part |
| `ui/component/LyricsSourcesSheet.kt` | `SwitchRow` is internal, for the canvas sheet |
| `ui/component/ModalBottomSheet.kt` | `canvasRows` slot in the song menu |
| `ui/screen/home/SettingScreen.kt` | The Canvas group |
| `ui/screen/player/NowPlayingScreen.kt` | Canvas menu rows and their sheets |
| `ui/screen/player/content/NowPlayingContentSpotify.kt`, `NowPlayingContentM3Expressive.kt`, `applemusic/AppleMusicShared.kt`, `NowPlayingContentSoundCloud.kt` | Best part button between the times; its dot on the seek bar (not on SoundCloud's moving waveform) |
| `core/` `data/.../LyricsCanvasRepositoryImpl.kt` | Spotify: only this very song and Spotify's own media. Apple: no wrong-length match. "Nothing there" is told apart from a failed request |
| `core/` `domain/.../CacheRepository.kt`, `data/.../CacheRepositoryImpl.kt` | `trimCache` |
| `core/` `media/media3-ui/.../MediaPlayerView.kt`, `media/media-jvm-ui/.../MediaPlayerView.kt` | Loops are drawn without their black bars; local files skip the canvas cache |
| `core/` `media/media-jvm/.../mpv/MpvPlayer.kt` | `setPlacement` (zoom and pan) |

## YouTube playback (`fork/resolver`)

- `fork/resolver`: InnerTubeX 0.14.0 from JitPack (Android and JVM; iOS keeps SimpMusic's own way). Raise that version when YouTube changes something.
- `core/domain/.../fork/`: the rules, with tests. `ForkWays` remembers what failed for a song, `ForkRecovery` counts retries, `ForkSkipLimit` limits skips. The last two follow Metrolist (GPL-3.0).
- `core/service/kotlinYtmusicScraper/.../ForkPlayer.kt`: puts our link into SimpMusic's player response.
- Order for one song: one InnerTubeX client (two when signed in), then PipePipe on the device, pipepipe.dev, BravePipe. Video pictures, casting and iOS go straight to SimpMusic's own way.
- Check against YouTube: `tools/build.sh resolver :fork-resolver:jvmTest -PliveStreams`

New files in core: `media/media3/src/{main,test}/java/com/maxrave/media3/fork/automix/`.

## Canvas

`fork/canvas` holds the rules and the loop search, with tests. `composeApp/.../fork/canvas` holds the settings, menu and lookups. `core/domain/.../fork` and the `FramedLoop.kt` files hold what core needs. iOS has no loop maker, so its rows stay hidden there.
| `gradle/libs.versions.toml` | Adds smbj (SMB folders) and the Jellyfin SDK, used only by `fork/sources` |

## Spotify

`fork/spotify` is the logic. `fork/spotifyapp` joins it to SimpMusic: sign-ins, YouTube Music, statistics, background work, and its own database file `fork_spotify.db`, so `MusicDatabase` has no table for it. `composeApp/.../fork/spotify` holds the screens. iOS has none of it, and its rows stay hidden there.

| File | Change |
|---|---|
| `composeApp/build.gradle.kts` | Depends on `:fork-spotifyapp` |
| `composeApp/.../di/ViewModelModule.kt` | Includes `spotifyUiModule` |
| `composeApp/.../ui/navigation/graph/AppNavigationGraph.kt` | `spotifyScreens` |
| `composeApp/.../ui/screen/home/SettingScreen.kt` | Settings > Spotify library |
| `composeApp/.../ui/screen/home/HomeScreen.kt` | "Made for you" shelf |
| `composeApp/.../ui/screen/library/LibraryScreen.kt` | Chip for Spotify playlists |
| `composeApp/.../composeResources/values/strings.xml` | `spotify_…` texts at the end |
