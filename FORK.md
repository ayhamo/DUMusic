# What this fork changes

Our code lives in `fork/<name>/` (module `:fork-<name>`). Every changed upstream line is marked `// fork` and listed here.

| File | Change |
|---|---|
| `settings.gradle.kts` | Includes every module in `fork/` |
| `androidApp/proguard-rules.pro`, `composeApp/proguard-desktop-rules.pro` | Keep InnerTubeX and its JavaScript engine |
| `core/service/kotlinYtmusicScraper/build.gradle.kts` | Android and JVM use `:fork-resolver` |
| `core/service/kotlinYtmusicScraper/.../YouTube.kt` | `player()` takes a `ForkAsk`, asks our resolver before `newPipePlayer`, and once more if everything failed |
| `core/service/kotlinYtmusicScraper/.../Extractor.android.kt`, `Extractor.jvm.kt` | Set our resolver; leave out an extractor whose link just failed for the song |
| `core/data/.../StreamRepositoryImpl.kt` | `getStream` passes the `ForkAsk` for audio |
| `core/data/.../MediaServiceHandlerImpl.kt`, `JvmMediaPlayerHandlerImpl.kt` | A song nothing can play is skipped (three in a row at most) instead of pausing |
| `core/media/media3/.../CrossfadeExoPlayerAdapter.kt` | Retries go through `ForkRecovery` and ask another way; lost connections are retried too |
| `core/media/media-jvm/.../MpvPlayerAdapter.kt` | The same, and it keeps the position, no longer reuses a link marked expired, and retries a song that was cut off |

## YouTube playback (`fork/resolver`)

- `fork/resolver`: InnerTubeX 0.14.0 from JitPack (Android and JVM; iOS keeps SimpMusic's own way). Raise that version when YouTube changes something.
- `core/domain/.../fork/`: the rules, with tests. `ForkWays` remembers what failed for a song, `ForkRecovery` counts retries, `ForkSkipLimit` limits skips. The last two follow Metrolist (GPL-3.0).
- `core/service/kotlinYtmusicScraper/.../ForkPlayer.kt`: puts our link into SimpMusic's player response.
- Order for one song: one InnerTubeX client (two when signed in), then PipePipe on the device, pipepipe.dev, BravePipe. Video pictures, casting and iOS go straight to SimpMusic's own way.
- Check against YouTube: `tools/build.sh resolver :fork-resolver:jvmTest -PliveStreams`
