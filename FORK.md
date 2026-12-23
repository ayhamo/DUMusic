# What this fork changes

Our code lives in `fork/<name>/` (module `:fork-<name>`). Every changed upstream line is marked `// fork` and listed here.

| File | Change |
|---|---|
| `settings.gradle.kts` | Includes every module in `fork/` |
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
