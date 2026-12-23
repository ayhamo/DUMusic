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

## Song analysis and mixing (`fork/analysis`, `fork/automix`)

Settings > Playback > Crossfade on Auto > "Mix on the beat" (off at first). SimpMusic's own AutoMix plays whenever it is off or a mix isn't ready.

| File | Change |
|---|---|
| `gradle/libs.versions.toml` | ONNX Runtime 1.32.0 (MIT) |
| `androidApp/proguard-rules.pro`, `composeApp/proguard-desktop-rules.pro` | Keep ONNX Runtime |
| `composeApp/.../strings.xml`, `SettingScreen.kt`, `SettingsViewModel.kt`, `ViewModelModule.kt` | "Mix on the beat", "Use Apple Music's beats", mix files |
| `composeApp/.../ui/component/ModalBottomSheet.kt` | `BestMixButton` in the queue |
| core/domain/.../DataStoreManager.kt, core/data/.../DataStoreManagerImpl.kt | `automixV2`, `automixAppleBeats` |
| `core/data/.../JvmMediaPlayerHandlerImpl.kt` | `swap` is one move |
| `core/media/media3/build.gradle.kts`, `core/media/media-jvm/build.gradle.kts` | Use `:fork-analysis` and ONNX Runtime |
| `core/media/media3/.../CrossfadeExoPlayerAdapter.kt` | Asks for the next songs' analyses; our mix also with a video picture |
| `core/media/media-jvm/.../MpvPlayer.kt` | `setFadeGain` (mpv's volume is cubic), `heardSecond`, `isPaused` |
| `core/media/media-jvm/.../MpvPlayerAdapter.kt` | The same as on the phone, with `MpvAutomix`; the crossfade no longer dips by 6 dB |

- `fork/analysis`: beats, bars, key, vocals, bass and loudness of a song, one song at a time on one slow thread. Results are small files (`song-analysis/songs`), not a database table: the version stays 36.
- Models, 32 MB, downloaded once and checked by SHA-256: Beat This! final0, 8 bit (CPJKU, MIT) and Open-Unmix umxhq vocals, 8 bit (Inria / SigSep, MIT).
- The phone mixes inside one player. The PC renders the mix to a file and a third mpv plays it (`fork/automix/MpvAutomix.kt`).
- `mixes.json` in the app's files (PC: `~/.simpmusic`) holds imported transitions.
- Tests: `tools/build.sh analysis :fork-analysis:jvmTest :fork-automix:jvmTest -PanalysisModels=<folder> -PrulebookSpec=<spec folder>`. `MpvAutomixTest` needs libmpv, see its header.
