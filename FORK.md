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

## YouTube playback (`fork/resolver`)

- `fork/resolver`: InnerTubeX 0.14.0 from JitPack (Android and JVM; iOS keeps SimpMusic's own way). Raise that version when YouTube changes something.
- `core/domain/.../fork/`: the rules, with tests. `ForkWays` remembers what failed for a song, `ForkRecovery` counts retries, `ForkSkipLimit` limits skips. The last two follow Metrolist (GPL-3.0).
- `core/service/kotlinYtmusicScraper/.../ForkPlayer.kt`: puts our link into SimpMusic's player response.
- Order for one song: one InnerTubeX client (two when signed in), then PipePipe on the device, pipepipe.dev, BravePipe. Video pictures, casting and iOS go straight to SimpMusic's own way.
- Check against YouTube: `tools/build.sh resolver :fork-resolver:jvmTest -PliveStreams`
| `androidApp/src/debug/AndroidManifest.xml` | New: the Automix phone test's receiver, debug builds only |
| `core/media/media3/build.gradle.kts` | Uses `:fork-automix` |
| `core/media/media3/.../di/Media3ServiceModule.kt` | A debug build's test songs come from the app's files |
| `core/media/media3/.../exoplayer/CrossfadeExoPlayerAdapter.kt` | Automix: a processor and sink per player, the mix in place of the Auto crossfade, pause and speed during a mix, the test queue |

New files in core: `media/media3/src/{main,test}/java/com/maxrave/media3/fork/automix/`.

## Playback extras

Our switches live in `core/domain/.../fork/ForkPrefs.kt`, stored through `DataStoreManager.getString`.

| File | Change |
|---|---|
| `core/media/media-jvm/.../mpv/MpvPlayer.kt`, `MpvPlayerAdapter.kt` | Normalize volume: each handle carries its song's level (`media-jvm/.../fork/SongLoudness.kt`). Surround and Dolby passthrough (`SurroundOutput.kt`): mpv's own options, a hook that reads the codec before the output opens, no fades or filters on a passed-through song |
| `core/media/media-jvm/.../mpv/MpvLibrary.kt` | mpv's hook calls |
| `core/data/.../JvmMediaPlayerHandlerImpl.kt` | A comment on the old, commented-out normalizer |
| `core/data/.../MediaServiceHandlerImpl.kt` | Normalize volume only turns songs down |
| `core/media/media-jvm/.../mpv/MpvPlayerAdapter.kt`, `core/media/media3/.../exoplayer/CrossfadeExoPlayerAdapter.kt` | Crossfade on Next and Previous: `skipTo` starts SimpMusic's own crossfade, a plain one when it is set to Auto (`core/domain/.../fork/SkipFade.kt`) |
| `composeApp/.../ui/screen/home/SettingScreen.kt` | Settings > Audio on the PC: Normalize volume, Surround and Dolby passthrough. Under Crossfade: Crossfade on Next and Previous |
| `composeApp/.../composeResources/values/strings.xml` | Our strings at the end |
| `core/data/.../db/MusicDatabase.kt`, `core/data/.../di/RepositoryModule.kt` | Database 37: one table, `saved_queue` (`SavedQueueEntity`, `SavedQueueDao`, `SavedQueuesImpl`) |
| `composeApp/.../ui/component/ModalBottomSheet.kt`, `.../applemusic/AppleMusicQueueView.kt` | One row above the queue: `fork/QueueTools.kt` (Undo, Saved queues) |
| `NowPlayingScreen.kt`, `ModalBottomSheet.kt`, `SharedViewModel.kt`, `LocalPlaylistViewModel.kt`, `SongSelectionViewModel.kt`, `NowPlayingBottomSheetViewModel.kt` | Every change the user makes to the queue runs inside `QueueUndo.change` (`core/domain/.../fork/QueueUndo.kt`; the rule is Metrolist's) |
| `AlbumViewModel.kt`, `PlaylistViewModel.kt`, `AlbumScreen.kt`, `PlaylistScreen.kt` | Sort by title or reversed, kept per page, and the queue follows it (`core/domain/.../fork/PageSort.kt`, `fork/PageSortButton.kt`) |
| `DesktopApp.kt`, `FolderPath.jvm.kt`, `FilePicker.jvm.kt`, `composeApp/build.gradle.kts`, `gradle.properties` | The portable PC app keeps its data in its own folder and updates itself (`fork/portable/`, `composeApp/.../fork/ForkUpdates.kt`, `DesktopUpdater.kt`). `fork.updateAddress` in `gradle.properties` is empty, so there is no updater yet |
| `SettingScreen.kt`, `SharedViewModel.kt` | SimpMusic's own update check is off (`OFFERS_SIMPMUSIC_RELEASES`): it offers SimpMusic's releases |
| `composeApp/.../ui/component/CreateSheet.kt` | "Saved queues" in the + sheet, for when nothing plays |
