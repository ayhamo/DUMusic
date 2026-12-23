# What this fork changes

Our code lives in `fork/<name>/` (module `:fork-<name>`). Every changed upstream line is marked `// fork` and listed here.

| File | Change |
|---|---|
| `settings.gradle.kts` | Includes every module in `fork/` |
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

## Canvas

`fork/canvas` holds the rules and the loop search, with tests. `composeApp/.../fork/canvas` holds the settings, menu and lookups. `core/domain/.../fork` and the `FramedLoop.kt` files hold what core needs. iOS has no loop maker, so its rows stay hidden there.
