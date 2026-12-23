# What this fork changes

Our code lives in `fork/<name>/` (module `:fork-<name>`). Every changed upstream line is marked `// fork` and listed here.

| File | Change |
|---|---|
| `settings.gradle.kts` | Includes every module in `fork/` |
| `gradle/libs.versions.toml` | Adds smbj (SMB folders) and the Jellyfin SDK, used only by `fork/sources` |
