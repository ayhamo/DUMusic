# What this fork changes

Our code lives in `fork/<name>/` (module `:fork-<name>`). Every changed upstream line is marked `// fork` and listed here.

| File | Change |
|---|---|
| `core/`, `.gitmodules` (removed) | SimpMusic keeps `core` in a repository of its own; here it is a folder, with its history. `scripts/merge-simpmusic.sh` merges the newest of both |
| `settings.gradle.kts` | Includes every module in `fork/`; a comment on `core` |
| `desktopApp/MEMORY_TUNING.md`, `docs/ios-port.md` | `core` is no submodule |
| `composeApp/.../extension/UIExt.kt` | One comment reworded, no code changed |
| `composeApp/.../values*/strings.xml` | "SimpMusic" is "DUMusic" wherever a text means this app, in every language. `tools/rename.py` in the workspace does it; run it after every merge. SimpMusic's services, credits and import format keep their name |
| Every app icon, the logo vectors (`mono.xml`, `monochrome.xml`), the "no cover" pictures `holder*.png`, `preview_widget.png`, `dmg-background.png`, `fastlane/.../images/{icon,featureGraphic}.png`, `iosApp/.../AppIcon.appiconset` | Our own drawing, made by `tools/icon.py` in the workspace |
| `AndroidManifest.xml`, `SettingScreen.kt`, `SharedViewModel.kt`, `expect/AppIcon*.kt` (removed), the `ic_launcher_{old_school,minimalism_*,pixel}` and `app_icon_option_*` files (removed) | No choice of app icons: the others were SimpMusic's |
| `CrashDialog.kt`, `MiniPlayerWindow.kt`, `ListenTogetherScreen.kt`, `AppLogFiles.kt`, `ShareImage.android.kt`, `Share*Sheet.kt`, `ListeningReceipt.kt`, `WrappedScreen.kt`, `AutoBackupWorker.kt`, `WindowsProtocolRegistrar.kt`, `iosApp/.../Info.plist` | Our name in titles, shared files and the backup folder (`Download/DUMusic`) |
| core: `Config.kt`, `JvmMediaPlayerHandlerImpl.kt`, `MpvPlayer.kt`, `discord/DiscordRpc.kt`, `kizzy/DiscordRPC.kt`, `CreatePlaylistBody.kt`, `FcastRenderer.kt`, `ListenBrainz.kt`, `Teal.kt`, `LoginSyncServer.kt` | The name other programs and services see |
| `composeApp/.../ui/screen/other/CreditScreen.kt` | The credit SimpMusic's licence asks for, and what this fork adds (`fork/about/ForkCredit.kt`, the same list as `NOTICES.md`) |
| core/service/ktorExt/.../CurlLoggerPlugin.kt, core/service/spotify/.../SpotifyClient.kt, core/service/kotlinYtmusicScraper/.../Ytmusic.kt, core/media/media3/.../Media3ServiceModule.kt | Requests are logged without sign-ins and bodies |
| `composeApp/src/commonMain/composeResources/values/strings.xml` | Names of the new lyrics sources, offset labels, Duet sides |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/component/LyricText.kt` | A duet line stands on its singer's side |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/component/LyricsView.kt` | Duet sides; reads all lyrics offsets together |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/component/LyricsOffsetControl.kt` | The bar names what its offset belongs to; the floating control uses `LyricsOffsetsBar` |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/component/FullscreenLyricsContent.kt` | Offset value and setter no longer passed to the offset control (lines removed) |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/component/LyricsSourcesSheet.kt` | Names of Musixmatch and PaxSenix |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/home/SettingScreen.kt` | All our settings stand together in `fork/ForkSettings.kt` ("Fork settings", after User interface) |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/player/NowPlayingScreen.kt` | `onLyricsOffsetChange` removed |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/player/content/NowPlayingContentState.kt` | `onLyricsOffsetChange` removed |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/player/content/NowPlayingContentSpotify.kt` | `LyricsOffsetsBar`; names of the new sources |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/player/content/NowPlayingExpressiveCards.kt` | `LyricsOffsetsBar`; names of the new sources |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/player/content/applemusic/AppleMusicLyricsView.kt` | Offset value and setter no longer passed; names of the new sources |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/viewModel/SettingsViewModel.kt` | Duet sides |
| `viewModel/base/BaseViewModel.kt` | Every view model can offer "Undo" for a queue change (`queueUndo`); a message that is a whole sentence stays longer (`NoticeDuration.kt`) |
| `composeApp/src/jvmTest/.../utils/ListenTogetherLinkTest.kt` | Our name in the test message |
| `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/viewModel/SharedViewModel.kt` | New sources; `getLyricsOffsetMs` is all offsets together, `setLyricsOffsetMs` removed |
| `composeApp/src/iosMain/kotlin/com/maxrave/simpmusic/expect/ui/MediaPlayerView.ios.kt` | All lyrics offsets together |
| `composeApp/src/jvmMain/kotlin/com/maxrave/simpmusic/ui/mini_player/MiniPlayerLayout.kt` | All lyrics offsets together |
| core/domain/.../data/model/lyrics/LyricsSource.kt (and its test) | Musixmatch and PaxSenix; a new user's order and what is on (`FIRST_RUN`, `OFF_AT_FIRST`) |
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
| `core/service/lyricsService/build.gradle.kts` | Its tests can read the rulebook (`-PrulebookSpec`) |
| `androidApp/proguard-rules.pro`, `composeApp/proguard-desktop-rules.pro` | Keep InnerTubeX and its JavaScript engine |
| `core/service/kotlinYtmusicScraper/build.gradle.kts` | Android and JVM use `:fork-resolver` |
| `core/service/kotlinYtmusicScraper/.../YouTube.kt` | `player()` takes a `ForkAsk`, asks our resolver before `newPipePlayer`, and once more if everything failed. The resolver works beside YouTube's first answer (`forkStart`) |
| `core/service/kotlinYtmusicScraper/.../Extractor.android.kt`, `Extractor.jvm.kt` | Set our resolver; leave out an extractor whose link just failed for the song |
| `core/data/.../StreamRepositoryImpl.kt` | `getStream` passes the `ForkAsk` for audio |
| `core/common/.../Config.kt`, `core/data/.../DataStoreManagerImpl.kt`, `StreamRepositoryImpl.kt` | A new user's defaults: the device's own country (`fork/DeviceCountry.kt`), Automix with Apple Music's beats, High Opus, animated artwork, Spotify canvas, music video canvas and the Best part button (`fork/canvas/CanvasSettings.kt`), SponsorBlock for the non-music part. Without Premium, High plays the medium stream. The Tidal tempo lookup runs beside the song instead of before it |
| `core/data/.../DatabaseDao.kt`, `LocalDataSource.kt`, `StreamRepositoryImpl.kt`, `MediaServiceHandlerImpl.kt`, `JvmMediaPlayerHandlerImpl.kt`, `SharedMediaPlayerHandler.kt` | Tidal's tempo and key are written into the song's row when they come (`setTidalMetadata`), which is not reported to YouTube as another play (`fork/TidalOnlyChange.kt`) |
| `core/data/.../di/DatabaseModule.kt` | The settings file is read once before anything else gets it (`fork/ReadOnce.kt`). Without it some starts of the phone app hang: car lights read it on the main thread, the song cache blocks the main thread for it, and each waits for the other |
| `core/data/.../StreamRepositoryImpl.kt` (`getFullMetadata`), `LyricsCanvasRepositoryImpl.kt`, `viewModel/SharedViewModel.kt` (`loadSharedMediaItem`) | A song opened by link gets YouTube Music's square cover, album and artist name instead of the wide picture that made it a video; one saved before is asked for again |
| `core/data/.../MediaServiceHandlerImpl.kt`, `JvmMediaPlayerHandlerImpl.kt` | A song nothing can play is skipped (three in a row at most) instead of pausing; without a connection it waits up to 10 minutes and plays on once it is back (`ConnectionWait`), and the button says Pause meanwhile; Play loads a failed song again (both player adapters). Moving the seek bar does nothing while the song has no length yet |
| `core/data/.../MediaServiceHandlerImpl.kt`, `JvmMediaPlayerHandlerImpl.kt`, `SharedMediaPlayerHandler.kt`, `DataStoreManagerImpl.kt` | What SponsorBlock skips before anybody chose is asked in one place (`fork/SkippedParts.kt`). While Automix is on, `fork/MixedSkips.kt` says when a part may be skipped |
| `App.kt` | Opening the same YouTube link twice works |
| `core/media/media3/.../CrossfadeExoPlayerAdapter.kt` | Retries go through `ForkRecovery` and ask another way; lost connections are retried too; a song waiting for the connection stays silent once the headphones are gone (`fork/HeadphonesGone.kt`) |
| `core/media/media-jvm/.../MpvPlayerAdapter.kt` | The same, and it keeps the position, no longer reuses a link marked expired, and retries a song that was cut off |
| `androidApp/src/debug/AndroidManifest.xml` | New: the Automix phone test's receiver, debug builds only |
| `core/media/media3/build.gradle.kts` | Uses `:fork-automix` |
| `core/media/media3/.../di/Media3ServiceModule.kt` | A debug build's test songs come from the app's files |
| `core/media/media3/.../exoplayer/CrossfadeExoPlayerAdapter.kt` | Automix: a processor and sink per player, the mix in place of the Auto crossfade, pause and speed during a mix, the test queue; tells `MixWindow` when a mix or crossfade begins (also `MpvPlayerAdapter.kt`) |
| `composeApp/build.gradle.kts` | Uses `:fork-canvas`, and `:media-jvm` on desktop (reads a loop's frames) |
| `composeApp/.../values/strings.xml` | Canvas and best part strings, at the end |
| `di/ViewModelModule.kt` | Includes `canvasModule` |
| `viewModel/SharedViewModel.kt` | The canvas lookup moved to `fork/canvas/SongCanvas.kt`; starts and stops it and the best part; shows a crossfade only until our mix's window ends (`shownState`) |
| `ui/component/LyricsSourcesSheet.kt` | `SwitchRow` is internal, for the canvas sheet |
| `ui/component/ModalBottomSheet.kt` | `canvasRows` slot in the song menu |
| `ui/screen/home/SettingScreen.kt` | The Canvas group |
| `ui/screen/player/NowPlayingScreen.kt` | Canvas menu rows and their sheets, not for own songs; the Automix overview |
| `ui/screen/player/content/NowPlayingContentSpotify.kt`, `NowPlayingContentM3Expressive.kt`, `applemusic/AppleMusicShared.kt`, `NowPlayingContentSoundCloud.kt` | Best part button between the times; its dot on the seek bar (not on SoundCloud's moving waveform) |
| `core/` `data/.../LyricsCanvasRepositoryImpl.kt` | Spotify: only this very song and Spotify's own media. Apple: no wrong-length match, and "(Official Video)" and the like leave the title before the search. "Nothing there" is told apart from a failed request. A saved Apple address that just failed to play is not used |
| `core/` `domain/.../CacheRepository.kt`, `media/media3/.../CacheRepositoryImpl.kt` | `trimCache` |
| `androidApp/.../SimpMusicApplication.kt` | Starts `androidApp/.../fork/OnScreenWatch.kt` (ours), which tells `AppOnScreen` on Android too: no loop is looked for or made with the screen off |
| `core/` `media/media3-ui/.../MediaPlayerView.kt`, `media/media-jvm-ui/.../MediaPlayerView.kt` | Loops are drawn without their black bars; local files skip the canvas cache; a clip that won't play is reported, and the next source is asked (`core/domain/.../fork/FailedClips.kt`) |
| `desktopServer/.../platform/VideoFrames.kt` | The same report on the PC (`reportFailure` in `media-jvm/.../fork/LoopPicture.kt`) |
| `core/` `media/media-jvm/.../mpv/MpvPlayer.kt` | `setPlacement` (zoom and pan) |

## YouTube playback (`fork/resolver`)

- `fork/resolver`: InnerTubeX at commit c49be6d7 (after 0.14.0, the one Metrolist 14.2.1 ships) from JitPack (Android and JVM; iOS keeps SimpMusic's own way). Raise that version when YouTube changes something.
- `core/domain/.../fork/`: the rules, with tests. `ForkWays` remembers what failed for a song, `ForkRecovery` counts retries, `ForkSkipLimit` limits skips. The last one follows Metrolist (GPL-3.0).
- `core/service/kotlinYtmusicScraper/.../ForkPlayer.kt`: puts our link into SimpMusic's player response.
- Order for one song: one InnerTubeX client (two when signed in), then PipePipe on the device, pipepipe.dev, BravePipe. Video pictures, casting and iOS go straight to SimpMusic's own way.
- Check against YouTube: `tools/build.sh resolver :fork-resolver:jvmTest -PliveStreams`

New files in core: `media/media3/src/{main,test}/java/com/maxrave/media3/fork/automix/`.

## Song analysis and mixing (`fork/analysis`, `fork/automix`)

Settings > Fork settings > Automix. It is on while crossfade is on, its length is Auto and `automixV2` is set (`core/domain/.../fork/AutomixSwitch.kt`: one switch sets all three, and off brings back the crossfade from before). SimpMusic's own AutoMix plays whenever a mix isn't ready.

| File | Change |
|---|---|
| `gradle/libs.versions.toml` | ONNX Runtime 1.32.0 (MIT); our version number: SimpMusic's plus .X. It stays at 2.10.0.X until SimpMusic passes 2.10.0 |
| `androidApp/proguard-rules.pro`, `composeApp/proguard-desktop-rules.pro` | Keep ONNX Runtime |
| `composeApp/.../strings.xml`, `SettingScreen.kt`, `SettingsViewModel.kt`, `ViewModelModule.kt` | Automix, "Use Apple Music's analysis", mix files, the Automix overview |
| `composeApp/.../ui/component/ModalBottomSheet.kt`, `.../applemusic/AppleMusicQueueView.kt` | `BestMixButton` in the queue: Best Mix and "Automix overview" |
| core/domain/.../DataStoreManager.kt, core/data/.../DataStoreManagerImpl.kt | `automixV2`, `automixAppleBeats` |
| `core/data/.../JvmMediaPlayerHandlerImpl.kt` | `swap` is one move |
| `core/media/media3/build.gradle.kts`, `core/media/media-jvm/build.gradle.kts` | Use `:fork-analysis` and ONNX Runtime |
| `core/media/media3/.../CrossfadeExoPlayerAdapter.kt` | Asks for the next songs' analyses; our mix also with a video picture; `inQueue` finds a song further down the queue for a preview; the next song's player is muted and always sought before a mix; a blend on Next waits up to 4 s for its song, then skips plainly (`SkipFade.kt`) |
| `core/media/media-jvm/.../MpvPlayer.kt` | `setFadeGain` (mpv's volume is cubic), `heardSecond` (with `clockLateSec`), `isPaused`, `opensAtMs`, `seeks` (how often it was sought); a seek while the file still opens counts |
| `core/media/media-jvm/.../MpvPlayerAdapter.kt` | The same as on the phone, with `MpvAutomix`; the crossfade no longer dips by 6 dB, and two loud songs in it stay under full level (`FadeGains.kt`); `openRendered` opens a mix or a preview; `openAgain` retries a next song that failed during its mix; a song that ends or fails unheard under its mix waits until the mix is over (`leftByMix`); `stop()` ends the mix too; `leaveMixFor` keeps pause, seek, next and previous working while the mix plays a next song that has no player yet; that song is found again when the queue was edited meanwhile (`MixQueue.kt`); Next then goes on where it is heard, Previous starts it again |
| `core/media/media-jvm/.../MpvPlayer.kt` | An addon's copy that has to be raised gets a peak guard, first in the filter chain (`fork/addons/RaisedCopy.kt`) |

- `fork/analysis`: beats, bars, key, vocals, bass and loudness of a song, one song at a time on one slow thread. Results are small files (`song-analysis/songs`), not a database table.
- Models, 26 MB, inside the app (`fork/analysis/src/jvmMain/resources/models`, their SHA-256 is in `ModelFilesTest`), laid out as files on first use: Beat This! final0, 8 bit (CPJKU, MIT) and FireRedVAD audio events (FireRedTeam, Apache-2.0).
- The phone mixes inside one player. The PC renders the mix to a file and a third mpv plays it (`fork/automix/MpvAutomix.kt`).
- A next song that loads slowly: the mix holds 25 s of it after the blend, so it plays on for 20 s while the song's own player loads, then passes over where it is heard. On an error that player tries again every 1.5 s. If the mix ends first, the song goes on at that second, not at its start (`InStep.starts`, `MpvAutomix.handOver`, the phone's `Automix.kt`).
- `mixes.json` in the app's files (PC: `~/.simpmusic`) holds imported and edited transitions. One that can't be read is never written over: nothing is saved until it is repaired or removed, and the overview says so, as it does after a failed write.
- SponsorBlock and mixes (`core/data/.../fork/MixedSkips.kt`): nothing is skipped in a mix nor in the part it brought a song in at, and a skip waits for a second of steady play. A part to skip at the song's end is the song's end for the planner (`core/domain/.../fork/MusicEnd.kt`, `ForkV2Automix.endOf`).
- A song followed by itself gets no mix of ours.
- After a change of the singing model only (`SongAnalyzer.SINGER_BEFORE`), an old analysis keeps everything but who sings, which is looked for again.
- Left out on purpose: a setting for how much a copy's length may differ.
- Loop mix (`fork/automix/plan/ForkV2Loop.kt`): plays by itself where both songs have bars without singing, or when picked. It goes through the same mixer as a blend, so the phone plays it in one player and the PC renders it to a file.
- "Automix overview" in the playing song's menu and above the queue (`composeApp/.../fork/mix`), on the PC also a button in the player's capsule (`desktopRust/src/ui/fork/mix/pill.rs`; in a narrow window the song beside it gives way, so that the button stays in sight), shows a pair's waveforms and plan, and changes, locks and previews it. It talks to `TransitionStudio` in core/domain; `fork/analysis/SavedTransitions.kt` answers. Preview of the playing song's mix makes the mix ready and moves the player to 10 s before it is heard (`QueueTransitions.hear`, `prepareMix` in both adapters); of a later pair it is a rendered file on a player of its own. A mix that is playing is shown as it plays (`ForkV2Playing`) and until its window ends: both players say so to `MixWindow` in core/domain, and what the apps show goes by its `shownState` and by `QueueTransitions.heard`, while Next, pause, seek and Best Mix go by the player's own `controlState` until the next song's player has taken over. An edit during it is for the next time.
- On the PC the overview is a card of its own (`desktopRust/src/ui/fork/mix/{sheet,controls,words}.rs`, drawn by `components/fork/{mix,mix_line,mix_parts}.rs`): song rows, the sound in three bands, every curve that leaves its rest, curves drawn freehand or point by point, the analysis' progress. A mix that is heard is shown until it is over (`QueueTransitions.follow` remembers the song it leaves), and the pair looked at stays while the queue has it. Undo goes back over drawings and what replaced them until the overview closes (`fork/analysis/EditUndo.kt`). Lock only marks an edit. `components/chip.rs` (SimpMusic's): a chosen chip that is off stays readable, and one can be bold, marked `// fork`. Phone and PC show the same `MixOverview` from `QueueTransitions.overview`; the bands and an analysis' steps are read only while an overview is open (`TransitionStudio.show`), on the phone also only while the app is in sight (`rest`).
- The phone's overview is a sheet (`composeApp/.../fork/mix/Transition{Sheet,Controls,Parts,Words}.kt`, drawn by `TransitionWaves.kt`) with the PC's contents. A control that is off says why when it is pressed, a tapped point goes with "Delete point", and songs land on whole beats. Files go through the pickers and `MixFilesViewModel` of the settings.
- The bands (`fork/analysis/SongBands.kt`: below 200 Hz, between, above 2.5 kHz, 40 a second) are kept beside a song's analysis. A song analysed before gets only them. `AnalysisWatch.kt` tells how far each song is; "Analyse the queue" looks up to 200 songs ahead, until they are done or it is stopped.
- On the PC a rendered mix carries each song's "Normalize volume" level (`SongLoudness.gain`). The decoded songs and the rendered file hold float samples (`PcmFile`, `RenderedMix`): a loud song's peaks go over full scale, and 16 bits would cut them off. Both songs of the coming mix are decoded at once, and the next song stays decoded for the mix out of it (`SongsAhead`).
- Lyrics decide where a song is sung, so the next song's are fetched and saved while the one before it plays (`core/data/.../fork/UpcomingLyrics.kt`, called by `SongAnalyses.want`), as the player would choose them; a plan waits up to 10 s for them. The overview shows the mix the player has made ready until an edit outdates it (`ForkV2Playing.Mix.outdated`), and its marker goes by the mix's own time (`TransitionStudio.heardSec`), as a loop takes a song's position back.
- One search (`fork/automix/plan/ForkV2BestSpot.kt`): Automix scores every exit, entry and length (8 or 4 bars) of a pair once and plays the best. A blend it finds starts in the last 30% of the song. A length the user set is the only one tried; a mix the user placed is not moved. No spot: drop-in, muffle, echo out or hand-over. Keys 2 or more steps apart on the circle of fifths: each second both songs are at full strength costs.
- Build-up and cue (`ForkV2Tools.kt`): the playing song's last beat repeats shorter and shorter into the next song's drop, or the next song jumps to its hook. Both are cue jumps of a deck (`ForkV2Mix.Deck.jumps`, played by `TempoDeck`). Saved mixes and mix files keep and play their own jumps, up to 16 a song (`ForkV2Cues.kt`); a jump of the next song may set its speed from there on. After the window the next song's EQ, filters and sends go back to rest in 60 ms. Places far from the mix are decoded ahead as parts of their own (`SongParts.kt`). An edited build-up keeps its roll; another length, beat match or preset gives the pair back to Automix or drops the roll.
- Tests: `tools/build.sh analysis :fork-analysis:jvmTest :fork-automix:jvmTest -PrulebookSpec=<spec folder>`. `MpvAutomixTest` needs libmpv, see its header.

## Canvas

`fork/canvas` holds the rules and the loop search, with tests. `composeApp/.../fork/canvas` holds the settings, menu and lookups. `core/domain/.../fork` and the `FramedLoop.kt` files hold what core needs. iOS has no loop maker, so its rows stay hidden there.
| `gradle/libs.versions.toml` | Adds smbj (SMB folders) and the Jellyfin SDK, used only by `fork/sources` |

## Addons

`fork/addons` finds and checks a song's copy, `fork/addonplay` holds the user's addons and decides when a copy plays, `composeApp/.../fork/addons` is the screens, `core/domain/.../fork/addons` what they talk through. Addresses are encrypted in `addons.json`, outside the backup. iOS has none of it, so its rows stay hidden there.

| File | Change |
|---|---|
| `composeApp/.../values/strings.xml` | Addon strings, at the end |
| `composeApp/.../di/ViewModelModule.kt` | Includes `addonsModule` |
| `composeApp/.../ui/screen/home/SettingScreen.kt` | The Addons group |
| `core/media/media3/build.gradle.kts`, `core/media/media-jvm/build.gradle.kts` | Use `:fork-addonplay` |
| `core/media/media3/.../di/Media3ServiceModule.kt`, `core/media/media-jvm/.../di/DesktopPlayerModule.kt` | Load the addon module first, and hand its copies to the player |
| `core/media/media3/.../exoplayer/CrossfadeExoPlayerAdapter.kt` | Lets the addon player swap the playing player, and asks it first when a song fails |
| `core/media/media3/.../service/mediasourcefactory/MergingMediaSourceFactory.kt` | A song whose copy is ready starts from it |
| `core/media/media3/.../fork/automix/Automix.kt` | Says when a mix takes over, so no swap happens inside it; plans none while a swap runs (`mayPlan`). `MpvAutomix.kt` does the same on the PC |
| `core/media/media-jvm/.../mpv/MpvPlayer.kt` | Plays a copy at its offset and level |
| `core/media/media-jvm/.../mpv/MpvPlayerAdapter.kt` | The same three things as on the phone |
| `composeApp/.../ui/screen/player/NowPlayingScreen.kt` | Addon rows in the menu, and the sheet for this song's source |
| `composeApp/.../ui/screen/player/content/NowPlayingContentState.kt`, `NowPlayingContentSpotify.kt`, `NowPlayingContentM3Expressive.kt`, `composeApp/.../ui/screen/MiniPlayer.kt` | The quality badge |
| `core/` `service/lyricsService/.../LyricsSourceSearch.kt`, `LyricsSourceResponses.kt`, `am/AMModels.kt`, `data/.../LyricsCanvasRepositoryImpl.kt`, `domain/.../LyricsCanvasRepository.kt`, `viewModel/SharedViewModel.kt` | The ISRC that lyrics are filed under is kept for the addon search (`core/domain/.../fork/KnownIsrcs.kt`), when title and length are surely this song's (`core/data/.../fork/LyricsIsrc.kt`) |

## Playback extras

Our switches live in `core/domain/.../fork/ForkPrefs.kt`, stored through `DataStoreManager.getString`.

| File | Change |
|---|---|
| `core/media/media-jvm/.../mpv/MpvPlayer.kt`, `MpvPlayerAdapter.kt` | Normalize volume: each handle carries its song's level (`media-jvm/.../fork/SongLoudness.kt`); an own song's comes from its ReplayGain (`OwnLoudness`, given by `DesktopPlayerModule.kt`). Surround and Dolby passthrough (`SurroundOutput.kt`): mpv's own options, a hook that reads the codec before the output opens, no fades or filters on a passed-through song |
| `core/media/media-jvm/.../mpv/MpvLibrary.kt` | mpv's hook calls |
| `core/data/.../JvmMediaPlayerHandlerImpl.kt` | A comment on the old, commented-out normalizer |
| `core/data/.../MediaServiceHandlerImpl.kt` | Normalize volume only turns songs down, and covers own songs by their ReplayGain (`fork/own/OwnLevel.kt`) |
| `core/media/media-jvm/.../mpv/MpvPlayerAdapter.kt`, `core/media/media3/.../exoplayer/CrossfadeExoPlayerAdapter.kt` | Crossfade on Next and Previous: `skipTo` starts SimpMusic's own crossfade, a plain one when it is set to Auto (`core/domain/.../fork/SkipFade.kt`); on the PC only when the next song is loaded. On the phone a song that fails while it fades in is reported once it is the current one (`reportFailedIncoming`), and a cancelled blend leaves a player alone that is in use by then |
| `composeApp/.../ui/screen/home/SettingScreen.kt` | Its rows Normalize volume, Surround and Dolby passthrough (PC) and Crossfade on manual skip (not on iOS, which has no such player) are in `fork/ForkSettings.kt` |
| `composeApp/.../composeResources/values/strings.xml` | Our strings at the end |
| `core/data/.../db/MusicDatabase.kt`, `core/data/.../di/RepositoryModule.kt` | Database 37: one table, `saved_queue` (`SavedQueueEntity`, `SavedQueueDao`, `SavedQueuesImpl`) |
| `composeApp/.../ui/component/ModalBottomSheet.kt`, `.../applemusic/AppleMusicQueueView.kt` | One row above the queue: `fork/QueueTools.kt` (Undo, Saved queues) |
| `NowPlayingScreen.kt`, `ModalBottomSheet.kt`, `SharedViewModel.kt`, `LocalPlaylistViewModel.kt`, `SongSelectionViewModel.kt`, `NowPlayingBottomSheetViewModel.kt` | Every change the user makes to the queue runs inside `QueueUndo.change` (`core/domain/.../fork/QueueUndo.kt`) |
| `AlbumViewModel.kt`, `PlaylistViewModel.kt`, `AlbumScreen.kt`, `PlaylistScreen.kt` | Sort by title or reversed, kept per page, and the queue follows it (`core/domain/.../fork/PageSort.kt`, `fork/PageSortButton.kt`) |
| `DesktopApp.kt`, `FolderPath.jvm.kt`, `FilePicker.jvm.kt`, `composeApp/build.gradle.kts`, `gradle.properties` | The portable PC app keeps its data in its own folder and updates itself (`fork/portable/`, `composeApp/.../fork/ForkUpdates.kt`, `DesktopUpdater.kt`). `fork.updateAddress` in `gradle.properties` is where it looks. `fork/portable/windows/link-runtime.ps1` links its Java from the modules SimpMusic lists in `desktopRust/packaging/runtime.sh` |
| `SettingScreen.kt`, `SharedViewModel.kt` | SimpMusic's own update check is off (`OFFERS_SIMPMUSIC_RELEASES`): it offers SimpMusic's releases |
| `ui/screen/home/HomeScreen.kt`, `SettingScreen.kt`, `SharedViewModel.kt`, `MainActivity.kt`, `IosBackgroundWork.kt` | SimpMusic's developer's own messages are off (`SHOWS_SIMPMUSIC_MESSAGES`): popups, banners, the line under the lyrics, blog notifications |
| `DesktopApp.kt`, `MiniPlayerWindow.kt` | Cover cache and mini player position of our own, so SimpMusic can run beside it |
| `composeApp/.../ui/component/CreateSheet.kt` | "Saved queues" in the + sheet, for when nothing plays |
| `androidApp/proguard-rules.pro`, `composeApp/proguard-desktop-rules.pro` | Own music: keep smbj |
| `androidApp/src/main/AndroidManifest.xml` | `READ_EXTERNAL_STORAGE` up to Android 12L, asked for when the user adds the phone's music |
| `androidApp/.../MainActivity.kt`, `composeApp/.../DesktopApp.kt`, `MainViewController.kt`, `utils/ComposeResUtils.kt` | Message when an own song can't be played |
| `androidApp/.../SimpMusicApplication.kt`, `composeApp/.../DesktopApp.kt` | Own covers load through `OwnCoverFetcher` |
| `composeApp/build.gradle.kts` | Source set `ownMusicMain` (Android and PC) with `:fork-ownmusic` |
| `composeApp/.../values/strings.xml` | Own music strings, at the end |
| `ui/screen/home/SettingScreen.kt`, `di/ViewModelModule.kt` | The Your music group and `ownMusicScreensModule` |
| `ui/component/ModalBottomSheet.kt`, `viewModel/NowPlayingBottomSheetViewModel.kt` | No dislike, download, share or YouTube link for an own song; radio when its source has one; the rows of `fork/own/OwnSongMenu.kt` |
| `core/` `service/ktorExt/.../AppOkHttp.kt` (both), `build.gradle.kts` | `OwnSongGuard`: a request with an own key in it never leaves the device |
| `core/` `data/.../di/RepositoryModule.kt` | Song, stream and lyrics repositories wrapped so own songs never reach YouTube |
| `core/` `data/.../CommonRepositoryImpl.kt`, `di/RepositoryModule.kt` | Kept own songs count as downloaded in the library (`fork/own/KeptInLibrary.kt`) |
| `core/` `data/.../librarysync/SyncChangeRecorder.kt`, `SyncSnapshot.kt`, `SyncEngine.kt`, `repository/LocalPlaylistRepositoryImpl.kt`, `genre/SongGenreFetcher.kt`, `scrobble/Scrobbler.kt` | Own songs are left out |
| `core/` `service/listenTogether/.../ListenTogetherSession.kt`, `service/discord/.../DiscordRpc.kt`, `service/kizzy/.../DiscordRPC.kt` | Own ids and covers are not sent |
| `core/` `domain/.../mediaservice/handler/MediaPlayerHandler.kt`, `data/.../MediaServiceHandlerImpl.kt`, `JvmMediaPlayerHandlerImpl.kt` | `ToastType.OwnSong`; a file that can't be decoded is skipped |
| `core/` `media/media3/build.gradle.kts`, `.../Media3ServiceModule.kt`, `LiveStreamPlayback.kt`, `WaveformReader.kt`, `CrossfadeExoPlayerAdapter.kt`, `DownloadUtils.kt` | Own songs play through `OwnSongDataSource`; not retried or downloaded as YouTube songs |
| `core/` `media/media-jvm/build.gradle.kts`, `.../StreamRelay.kt`, `MpvPlayerAdapter.kt`, `DesktopPlayerModule.kt`, `DownloadUtils.kt` | The same on the PC, through the relay's `/own` address |
| `ui/screen/library/LibraryScreen.kt`, `ui/screen/home/HomeScreen.kt`, `ui/screen/other/SearchScreen.kt` | Own music: the row in Library, shelves on Home, results above YouTube's |
| `viewModel/SharedViewModel.kt`, `ui/component/LyricsSourcesSheet.kt`, `.../content/NowPlayingContentSpotify.kt`, `NowPlayingExpressiveCards.kt`, `applemusic/AppleMusicLyricsView.kt` | "Local sources" as a lyrics source |
| `core/` `domain/.../lyrics/LyricsSource.kt`, `repository/LyricsCanvasRepository.kt`, `data/.../LyricsCanvasRepositoryImpl.kt`, `service/lyricsService/.../TimedPieces.kt` | The same: `OWN`, `getOwnLyrics`, and `toRichSyncWords` is public |
| `core/` `data/.../MediaServiceHandlerImpl.kt`, `JvmMediaPlayerHandlerImpl.kt` | `OwnPlays` hears what plays and what was heard |
| `core/` `data/.../di/RepositoryModule.kt`, `service/kotlinYtmusicScraper/.../YouTube.kt` | Own plays in YouTube's history: `OwnHistory`, `playbackTracking` |
| `ui/navigation/graph/LibraryScreenGraph.kt`, `ListScreenGraph.kt` | Pages of the own library; an own album or artist opens there |

## Spotify

`fork/spotify` is the logic. `fork/spotifyapp` joins it to SimpMusic: sign-ins, YouTube Music, statistics, background work, and its own database file `fork_spotify.db`, so `MusicDatabase` has no table for it. `composeApp/.../fork/spotify` holds the screens. iOS has none of it, and its rows stay hidden there.

| File | Change |
|---|---|
| `composeApp/build.gradle.kts` | Depends on `:fork-spotifyapp` |
| `composeApp/.../di/ViewModelModule.kt` | Includes `spotifyUiModule` |
| `composeApp/.../ui/navigation/graph/AppNavigationGraph.kt` | `spotifyScreens` |
| `composeApp/.../ui/screen/home/SettingScreen.kt` | Settings > Spotify library |
| `composeApp/.../ui/screen/home/HomeScreen.kt` | "Made for you" shelf; the sources above and below YouTube Music's shelves, in the user's order (`fork/home`) |
| `composeApp/.../ui/screen/library/LibraryScreen.kt` | Chip for Spotify playlists |
| `composeApp/.../composeResources/values/strings.xml` | `spotify_…` texts at the end |
| `ui/component/FullscreenLyricsContent.kt` | The animated cover plays in the wide fullscreen view too |
| `androidApp/.../SimpMusicApplication.kt`, `AndroidManifest.xml`, `composeApp/.../DesktopApp.kt` | Kept offline: the worker that fetches (`androidApp/.../fork/KeptMusic*.kt`), its foreground service type, and the same while the PC app runs |
| `ui/component/ModalBottomSheet.kt`, `viewModel/LibraryDynamicPlaylistViewModel.kt` | Keep an own song offline from its menu; Downloaded removes own songs too |
| `viewModel/SharedViewModel.kt` | A station's live title in the player; lyrics are searched by the artist without " - Topic" |
| `App.kt` | `OwnContinueOffer`: asks about the other device's queue |
| `core/` `data/.../MediaServiceHandlerImpl.kt`, `JvmMediaPlayerHandlerImpl.kt`, `scrobble/Scrobbler.kt`, `domain/.../LiveStreamRegistry.kt` | A station is live and never a play |
| `core/` `media/media3/.../CrossfadeExoPlayerAdapter.kt`, `MergingMediaSourceFactory.kt`, `media/media-jvm/.../MpvPlayerAdapter.kt` | Next own songs fetched early; a station plays as an endless file |
| `core/` `media/media3/.../SimpleMediaSessionCallback.kt`, `AndroidManifest.xml` | "Your music" in Android Auto (`fork/own/OwnMusicInCar.kt`) and its covers (`OwnCoverProvider.kt`) |
| `androidApp/build.gradle.kts` | Built without Sentry: our app reports to nobody |
| `androidApp/build.gradle.kts`, `res/values/app_name.xml`, `res/xml/shortcuts.xml`, `desktopApp/build.gradle.kts`, `composeApp/.../values/app_name.xml`, `DesktopApp.kt` | Own name ("DUMusic") and id `app.dumusic`; the installed PC app keeps its files in `~/.dumusic`, so SimpMusic can be installed beside it |
| `androidApp/.../MainActivity.kt` | The check for renamed SimpMusic releases is left out |
| `ui/screen/other/CreditScreen.kt`, `ui/screen/home/SettingScreen.kt` | No links to SimpMusic's bug tracker (`OFFERS_SIMPMUSIC_RELEASES`): our bugs are not theirs |
| `ui/screen/player/NowPlayingScreen.kt` | A cover left between two songs by an interrupted slide is put in place (`fork/SettledCover.kt`) |
| `core/media/media-jvm/.../mpv/MpvPlayer.kt` | `catchUp`: exact small speed changes of a silent player, for mixes and addon copies. mpv resamples with its longest filter, which keeps the highs |
| `ui/component/lyrics/ShareLyricsCard.kt`, `ui/screen/home/wrapped/cards/WrappedShareCard.kt` | The app's own name on shared cards |
| `core/` `common/.../AppIdentity.kt`, `data/.../ListenTogetherModule.kt` | Our own name in requests |
| `core/` `data/.../BrowserLoginRepositoryImpl.kt` | Looks for browsers in the person's folder, not the app's |
| `androidApp/src/main/AndroidManifest.xml` | Without the telemetry hook of ONNX Runtime; `OnnxReports` in `:fork-analysis` turns the rest off before its library loads |

## Fixes from the audit of 2026-12-23

| File | What changed |
|---|---|
| `core/` `data/.../librarysync/SyncApplier.kt`, `SyncEngine.kt`, `SyncWire.kt` | Own songs keep their place when an order syncs (`OwnSongsInSync.kt`); a playlist keeps its own cover (`PlaylistMeta.ownCover`) |
| `core/` `data/.../db/MusicDatabase.kt`, `composeApp/.../SettingsViewModel.kt` and its `android`, `jvm`, `ios` parts | A backup is read to its end and checked before anything is overwritten (`BackupDatabase.kt`, `RefuseBackup.kt`); devices are unpaired only after that. iOS has no check |
| `core/` `data/.../mediaservice/LongTrackResume.kt`, `domain/.../MediaPlayerHandler.kt` | A saved queue starts at its own second |
| `core/` `media3/.../CrossfadeExoPlayerAdapter.kt` | A retry after a connection error doesn't start a paused song |
| `composeApp/.../ui/screen/home/HomeScreen.kt` | Own shelves stay when YouTube's home is empty or offline (`HomeOffline.kt`) |
| `composeApp/.../viewModel/PlaylistViewModel.kt` | A sorted playlist plays once all pages are loaded, or after 10 s with what is there |
| `composeApp/src/jvmMain/.../WindowsProtocolRegistrar.kt`, `DesktopApp.kt`, `expect/OpenUrl.jvm.kt` | The portable launcher gets the links; a scheme another app holds is taken only for a login (`LoginLinks.kt`) |
| `composeApp/src/jvmMain/.../expect/ui/FilePicker.jvm.kt` | The saver never overwrites a file (`FreeFile.kt`) |
| `desktopApp/build.gradle.kts`, `desktopApp/.../Main.kt`, `conveyor.conf`, `scripts/wrap-mac-dmg.sh` | Our name and id in every package; no `vcs-url` until there is a public repository; the Windows installer gets the first three numbers of our version |
| `composeApp/.../composeResources/files/legal_disclaimer.md`, `ui/screen/other/CreditScreen.kt` (comment) | The disclaimer is ours: our name, music from own sources, and no address of SimpMusic's developer. After a merge keep ours |
| `core/` `service/discord/.../DiscordRpc.kt`, `service/kizzy/.../DiscordRPC.kt` | No SimpMusic logo and no link to it; the button opens the song on YouTube Music |
| `fastlane/metadata/android/{en-US,vi-VN}/{title,short_description,full_description}.txt` | Our own texts. After a merge keep ours |
| `androidApp/build.gradle.kts` | `LICENSE`, `NOTICES.md` and `licenses/` go into the APK as `assets/notices` (tasks `…LicenceTexts`) |
| `scripts/windows/install.bat` | The package name is read from the .msix, so an installed SimpMusic is never removed |
| `README.md` | Ours. After a merge keep ours |
| `.github/simpmusic/` | SimpMusic's workflows, issue forms, funding links and `CONTRIBUTING.md`, moved here so that GitHub uses none of them |
| `androidApp/src/main/AndroidManifest.xml` | WRITE_EXTERNAL_STORAGE up to Android 10: saving a lossless file needs it there |
| `core/` `media-jvm/.../MpvPlayerAdapter.kt`, `media3/.../CrossfadeExoPlayerAdapter.kt` | `isAlone` for the addon players |
| `core/` `data/.../MediaServiceHandlerImpl.kt`, `JvmMediaPlayerHandlerImpl.kt` | An own song that ends the queue is reported to its server (`ownPlays.onPlayerEnded`); a downloaded song that fails is skipped without asking YouTube |
| `core/` `media-jvm/.../MpvPlayerAdapter.kt`, `media3/.../CrossfadeExoPlayerAdapter.kt` | `release()` ends a planned or playing mix; on the phone the last song of a queue is not mixed into itself |
| `core/` `service/lyricsService/.../LrcTextParser.kt` | Two digits after the point are hundredths: such lines came up to 0.9 s early |
| `core/` `media3/.../CrossfadeExoPlayerAdapter.kt` | `Automix` also hears whether mixing is on, for saved mixes of songs not analysed yet |

- Song speeds from imported Spotify mixes: `MpvPlayer.songSpeed` and `setRate`, `MpvPlayerAdapter` and `CrossfadeExoPlayerAdapter` (`currentSongSpeed`, `nextSongSpeed`, `parametersOf`). They count only with "Mix on the beat" on, the user's speed at x1, and no casting or Listen Together.

## Fixes to playback and lyrics

| File | Change |
|---|---|
| `core/` `data/.../MediaServiceHandlerImpl.kt`, `JvmMediaPlayerHandlerImpl.kt`, `SharedMediaPlayerHandler.kt` | A late SponsorBlock answer no longer lands on the next song |
| `core/` `media3/.../CrossfadeExoPlayerAdapter.kt` | The system equalizer follows from player to player: the old audio session is closed and the new one opened |
| `core/` `service/lyricsService/.../SimpMusicLyrics.kt` | LRCLIB is left alone for as long as it asks after "too many requests" (`fork/RequestPause.kt`) |
| `core/` `service/lyricsService/.../LrcTextParser.kt` | Reads other ways to write a time, and lines with several times (`fork/LrcTimes.kt`) |
| `core/` `domain/.../utils/TrackMatch.kt` | "Remastered 2011" doesn't count when titles are compared (`fork/RemasterWords.kt`) |
| `core/` `data/.../di/RepositoryModule.kt` | A finished download gets its lyrics right away (`fork/DownloadLyrics.kt`), the next song's are saved ahead for Automix (`fork/UpcomingLyrics.kt`). A song already stored as downloaded is not written again when the phone reports it, so its download date stays (`fork/own/OwnSongRepository.kt`): drop this when SimpMusic no longer reports every finished download each time |
| `desktopServer/.../PlayerBridge.kt`, `ArtistRoutes.kt` | Knows the message for an own song that can't be played, and tells artists of the same name apart. `wire.json` (made by its test) has our fields |

## More fixes and small features

| File | Change |
|---|---|
| `core/` `service/aiService/.../AiClient.kt`, `AiService.kt`, `domain/.../DataStoreManager.kt`, `data/.../DataStoreManagerImpl.kt`, `DatabaseModule.kt`, `CommonRepositoryImpl.kt`, `LyricsCanvasRepositoryImpl.kt`, `composeApp/.../SettingsViewModel.kt`, `SharedViewModel.kt`, `values*/strings.xml` | Newer default models for AI translation, one key per service (`fork/AiKeys.kt`), and a message when a translation fails (`fork/AiFailureNotice.kt`) |
| `composeApp/.../SearchViewModel.kt`, `SearchScreen.kt` | Suggestions are asked for after a pause in typing, and a late answer is dropped (`fork/LatestRequest.kt`) |
| `composeApp/.../UIExt.jvm.kt`, `DesktopApp.kt`, `FullscreenLyricsContent.kt` | The PC's screen stays on while lyrics play in a visible window (`fork/ScreenAwake.kt`) |
| `composeApp/.../WrappedViewModel.kt`, nine `values-*/strings.xml` | Last year's Wrapped stays until the new year has 30 days with music (`fork/WrappedYearToShow.kt`) |
| `composeApp/.../HomeViewModel.kt`, `HomeScreen.kt` | A failed reload keeps the shelves of the same account and chip, and tries again (`fork/home/HomeReload.kt`) |
| `androidApp/.../MainActivity.kt`, `composeApp/.../SearchScreen.kt` | An opened link is handled once, and the recognition sheet doesn't come back after a restart |
| `composeApp/.../ui/screen/MiniPlayer.kt` | A swipe back always goes to the previous song |
| `composeApp/.../DesktopApp.kt` | Small covers are shrunk smoothly (`fork/picture/SmoothImageDecoder.kt`) |
| `core/` `domain/.../MediaPlayerInterface.kt`, `MediaPlayerHandler.kt`, `data/.../MediaServiceHandlerImpl.kt`, `JvmMediaPlayerHandlerImpl.kt`, `SharedMediaPlayerHandler.kt`, `media/.../CrossfadeExoPlayerAdapter.kt`, `MpvPlayerAdapter.kt`, `composeApp/.../SharedViewModel.kt`, our `BestMix.kt` | Songs added by hand stay next through shuffle and play in the order added (`fork/AddedNext.kt`) |
| `core/` `media/media3/.../CrossfadeExoPlayerAdapter.kt`, `Media3ServiceModule.kt`, `DownloadUtils.kt` | Damaged stored songs are fetched again (`fork/DamagedSongs.kt`, `fork/AroundDownloads.kt`). The next song is tried again after a lost connection, and no fade goes into a failed player |
| `core/` `media/media3/.../CoilBitmapLoader.kt` | Covers reach the system in sRGB (`fork/SrgbBitmap.kt`) |
| `core/` `media/media3/.../CrossfadeExoPlayerAdapter.kt`, `MergingMediaSourceFactory.kt` | A music video whose picture fails still plays its sound |
| `core/` `data/.../ListenTogetherPlaybackBridge.kt`, `ListenTogetherRepositoryImpl.kt`, `ListenTogetherModule.kt`, `domain/.../ListenTogetherModels.kt`, `service/listenTogether/.../ListenTogetherSession.kt` | A new host takes in the room's song before sharing its own player (`fork/HostTakeover.kt`, `fork/RoomSongs.kt`), and a reconnect applies the room's state. The host's own songs never reach the room (`fork/RoomPrivacy.kt`), and a guest's SponsorBlock leaves skipping to the host (`fork/RoomGuest.kt`). `RoomCommands.kt` is new. `core/data/build.gradle.kts`: virtual time for its test |
| `core/` `data/.../ImportRepositoryImpl.kt`, `domain/.../ImportRepository.kt`, `ImportData.kt`, `composeApp/.../SettingScreen.kt`, `strings.xml` | An import waits when YouTube limits searches (`fork/PatientSearch.kt`) |
| `core/` `data/.../LyricsCanvasRepositoryImpl.kt`, `ArtistRepositoryImpl.kt`, `LocalDataSource.kt`, `DatabaseDao.kt`, `domain/.../LyricsCanvasRepository.kt`, `ArtistRepository.kt`, `service/lyricsService/.../SimpMusicLyricsClient.kt`, `composeApp/.../ArtistViewModel.kt` | Artist pictures only from the same artist (`fork/ArtistChoice.kt`) |
| `core/` `service/kotlinYtmusicScraper/.../Ytmusic.kt`, `YouTube.kt`, `data/.../SearchRepositoryImpl.kt` | Signed in, songs are searched without the account too (`fork/PublicSongs.kt`) |
| `composeApp/.../App.kt`, `SearchScreen.kt`, `AppNavigationGraph.kt`, `strings.xml`, `androidApp/.../AndroidManifest.xml` | Opens Spotify and Apple Music links (`fork/spotifyapp/.../links/`, `composeApp/.../fork/links/`) |

## The PC app (`desktopRust`, `desktopServer`)

SimpMusic's new PC app is a window in Rust and a Kotlin server behind it. Ours is in `desktopRust/src/{api,models,components,ui}/fork`, `desktopRust/src/fork`, `desktopServer/.../server/{bridge,route}/fork`, `core/domain/fork` and `fork/`. A rule is written once, in core or `fork/`, and the phone uses the same one. Lines in SimpMusic's files carry `// fork`; the plain name change below doesn't.

In the server (`desktopServer/src/main/kotlin/.../server`):

| File | What we changed |
|---|---|
| `Main.kt` | Builds our parts, sends their events, keeps its data in the app's own folder |
| `bridge/PlayerBridge.kt`, `Menus.kt`, `route/player/SongRoutes.kt`, `route/page/LocalPlaylistRoutes.kt` | Own songs, station titles, a crossfade shown only until our mix's window ends (`shownState`), undo for queue changes; a queue change that fails answers with an error and no longer ends the server; adding or removing several songs says for how many it worked and that YouTube missed some, as in the Compose app |
| `bridge/Accounts.kt`, `bridge/BrowserSignIn.kt`, `Main.kt`; core: `AccountRepository(Impl).kt`, `BrowserLoginRepository(Impl).kt`, `ChromiumCookieReader.kt`, `SafeStorageKey.kt`, `AccountMenuResponse.kt`, `YouTube.kt`, `Ytmusic.kt` | SimpMusic 3.0.0's own fix, taken early: a sign-in from a browser is renewed (app 3db1c1ab0 and 62958fc94, core 17d89abd9 and 15d64d51c). Theirs replaces it at the merge. Ours keeps the browser profile in the settings (`bridge/fork/BrowserProfiles.kt`), because their database change would clash. Also ours: a sign-in that is being saved is never cut off, one that fails gives the account before back, an account without a handle is renewed only within the same browser login (same SAPISID), and signing out empties `ytdlp-cookie.txt` |
| `bridge/SettingsTable.kt`, `SettingsPages.kt`, `SettingsJobs.kt`, `UiPreferences.kt`, `route/settings/SettingsRoutes.kt` | Our settings, every lyrics service's own key, what the restore says |
| `bridge/Duties.kt`, `route/page/HomeRoutes.kt` | No releases, messages or banners of SimpMusic |
| `platform/VideoFrames.kt`, `route/player/VideoRoutes.kt` | Moving covers and music video loops with their framing |
| `route/player/LyricsRoutes.kt` | Lyrics sources, offsets, and why a translation failed |
| `route/page/CollectionRoutes.kt`, `LibraryRoutes.kt`, `PlaylistRoutes.kt`, `SearchRoutes.kt` | Own songs, Wrapped's year, a page that failed is not the end, square pictures |
| `http/Dto.kt`, `test/resources/wire.json`, `build.gradle.kts`, `proguard-rules.pro` | Our answers, our modules, `forkServer` for the package |

In the window (`desktopRust/src`):

| File | What we changed |
|---|---|
| `main.rs`, `lib.rs`, `server.rs`, `server/runtime.rs`, `last_start.rs`, `artwork.rs`, `ui/shell.rs`, `ui/session.rs`, `ui/usage.rs` | Start from the portable folder, an exit code the launcher can go by, our parts in the window |
| `platform/{instance,mod,tray,windows}.rs`, `Cargo.toml` | Beside an installed SimpMusic, links, screen awake |
| `api/{contract,mod,services,video}.rs`, `models/{lyrics,mod,player,settings}.rs` | Our answers and settings |
| `ui/home.rs`, `ui/home/{launch,links,shelves}.rs`, `ui/dialogs/update.rs`, `ui/pages/settings/{credits,interface}.rs`, `ui/menus/simple.rs` | Our shelves and their order, tips, our updates, no requests or bug links of SimpMusic |
| `api/{menu,local_playlist}.rs`, `ui/pages/local_playlist/changes.rs`, `tests/rendering_checks/library/serving.rs` | What the server is to say after adding or removing several songs |
| `ui/pages/settings/*.rs`, `components/text_field.rs` | Our groups together after User interface, under "Fork settings" (`ui/fork/settings.rs`) |
| `ui/pages/{album,playlist,mod}.rs`, `ui/pages/library/*.rs`, `components/collection.rs`, `components/sheet_lists.rs` | Sort, duration, Spotify and own lists, the next page is asked for again when it fails |
| `ui/pages/search.rs`, `ui/pages/search/*.rs` | Own results, says when a search failed, another filter searches again |
| `ui/pages/wrapped/*.rs`, `ui/pages/analytics/load.rs` | The year comes from the server |
| `ui/lyrics/*.rs`, `components/lyrics/*.rs` | Offsets, sources, duets, sides |
| `ui/menus/{cover,mod,song}.rs` | Our rows, and only what fits for own songs |
| `ui/player/**`, `ui/player_bar.rs`, `components/{capsule,glow,hero_carousel,playback,swipe}.rs`, `components/{apple,expressive,soundcloud}/*.rs`, `ui/video/*.rs`, `artwork/tile.rs` | Best part, Automix, song quality, moving covers |
| `ui/mini_window/mod.rs` | A held key skips one song |
| `components/{crash,states}.rs`, `components/{room,share,wrapped}/*.rs`, `ui/notify.rs`, `ui/share/*.rs`, `ui/pages/app_log/tail.rs`, `ui/pages/room/link.rs`, `assets/{mono,playlist-monochrome}.svg`, server `platform/CrashReports.kt` | The app's name and picture |

## Faults of SimpMusic we fixed; take theirs once they fix it

Look here first at every merge. Theirs is in: ours goes out. Theirs covers only a part: take theirs and keep the missing part.

| File | Fault |
|---|---|
| `core/` `domain/.../DownloadHandler.kt`, `media/media3/.../DownloadUtils.kt`, `androidApp/.../MainActivity.kt` | Downloads a force stop left unfinished stood still until another download started |
| `core/` `media/media3/.../CrossfadeExoPlayerAdapter.kt` | "Skip silence" was saved but never reached the player. Off in a Listen Together room |
| `composeApp/.../SearchViewModel.kt`, `SearchScreen.kt` | A slow old search replaced a newer one, another filter showed old results, no connection said "No results found", and Retry forgot the filter (uses `fork/LatestRequest.kt`) |
| `composeApp/.../ui/screen/MiniPlayer.kt` | A cancelled swipe changed the song, swipe limits were in pixels, the row went against the finger from right to left, and the spinner didn't take the pause tap |
| `composeApp/.../FullWidthItems.kt` | A cancelled swipe left the row moved, its limit was in pixels, and it went the wrong way from right to left |
| `composeApp/.../App.kt`, `androidApp/.../AndroidManifest.xml` | `/embed/` and `/v/` links opened the app and nothing happened; `/live/` was not taken (`fork/links/VideoLink.kt`) |
| `composeApp/.../ArtistScreen.kt`, `ArtistViewModel.kt` | Shuffle and Radio only said "Error" for artists YouTube gives none |
| `composeApp/.../SongSelectionViewModel.kt`, `strings.xml` | Adding or removing several songs stopped when the page was left, said it was done even if some failed, and never said that YouTube missed them (`core/domain/.../fork/PlaylistChange.kt`) |
| `composeApp/.../HomeScreen.kt` | Song rows had one height at every text size, so large text was cut (`fork/home/SongRowHeight.kt`) |
| `core/` `data/.../SongRepositoryImpl.kt`, `MediaServiceHandlerImpl.kt`, `JvmMediaPlayerHandlerImpl.kt`, `domain/.../SongRepository.kt`, `composeApp/.../PlaylistViewModel.kt`, `PlaylistScreen.kt` | A single failed request for the next songs counted as the end (now the third one, and only with a connection): the queue lost the rest of its playlist, and the playlist page stored, downloaded and copied its first part as the whole. The page now says "Error" after the third time and asks again when the user scrolls down or wants all songs. A queue started on a playlist's page asked for the rest in the wrong place (`fork/NextSongsRetry.kt`, `fork/PageToken.kt`) |
| `core/` `data/.../PlaylistRepositoryImpl.kt` | When a later page of the library's playlists failed, the first ones replaced the offline list. A page token YouTube repeats loaded forever |
| `core/` `data/.../MediaServiceHandlerImpl.kt`, `JvmMediaPlayerHandlerImpl.kt` | With shuffle on, Endless queue added its radio whenever a song from the end of the playlist played (`fork/QueueEnd.kt`) |
| `core/` `media/.../CrossfadeExoPlayerAdapter.kt`, `MpvPlayerAdapter.kt`, `domain/.../MediaPlayerInterface.kt`, `data/.../MediaServiceHandlerImpl.kt`, `JvmMediaPlayerHandlerImpl.kt` | A saved playback speed stayed on in a Listen Together room, and the device drifted from the others |
| `core/` `data/.../LocalDataSource.kt` | The search in a local playlist told large from small letters outside A to Z, as in "él" and "Él" (`fork/SearchSpellings.kt`) |
| `core/` `data/.../createDataStore.kt`, `DataStoreManagerImpl.jvm.kt` | A damaged settings file stopped the app at every start (`fork/DamagedSettings.kt`) |
| `core/` `service/lyricsService/.../HangulRomanizer.kt` | A final ㅎ was written as "t" or "h" in romanized Korean lyrics: "jotda" for 좋다 (`fork/FinalHieut.kt`) |
| `core/` `data/.../DatabaseModule.kt` | Restoring a backup closed the database under queries still running, which can end the whole app (`fork/SafeCloseDriver.kt`) |
