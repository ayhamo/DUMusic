# What this fork changes

Our code lives in `fork/<name>/` (module `:fork-<name>`). Every changed upstream line is marked `// fork` and listed here.

| File | Change |
|---|---|
| `settings.gradle.kts` | Includes every module in `fork/` |
| `androidApp/src/debug/AndroidManifest.xml` | New: the Automix phone test's receiver, debug builds only |
| `core/media/media3/build.gradle.kts` | Uses `:fork-automix` |
| `core/media/media3/.../di/Media3ServiceModule.kt` | A debug build's test songs come from the app's files |
| `core/media/media3/.../exoplayer/CrossfadeExoPlayerAdapter.kt` | Automix: a processor and sink per player, the mix in place of the Auto crossfade, pause and speed during a mix, the test queue |

New files in core: `media/media3/src/{main,test}/java/com/maxrave/media3/fork/automix/`.
