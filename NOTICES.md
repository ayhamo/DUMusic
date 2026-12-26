# Notices

DUMusic is a changed version of SimpMusic. It is not made or supported by SimpMusic's developer.

Based on SimpMusic by maxrave-dev - https://github.com/maxrave-dev/SimpMusic

## Licence

GPL-3.0 with SimpMusic's additional terms, see `LICENSE`. The parts that come from AutoMix are under AGPL-3.0, see `licenses/AGPL-3.0.txt`: the transition planner and mixer in `fork/automix`, and the players' side of it in `core/media`.

SimpMusic's own credits stay where SimpMusic has them: in its source files, in the app's Credits screen and in its list of libraries.

## Added in this fork

| Work | Licence | Used for |
|---|---|---|
| [Metrolist](https://github.com/MetrolistGroup/Metrolist) | GPL-3.0 | InnerTubeX, the library that finds YouTube's audio. Adapted code: matching a song with its Spotify canvas, the sides of singers in lyrics, the limit on skipped songs, and waiting when YouTube limits an import |
| [AutoMix](https://github.com/heydavidf/automix) by heydavidf | AGPL-3.0 | The base of "Mix on the beat" |
| [Beat This!](https://github.com/CPJKU/beat_this) | MIT, `licenses/beat_this-MIT.txt` | The model that finds a song's beats; ships in the app |
| [FireRedVAD](https://github.com/FireRedTeam/FireRedVAD) by FireRedTeam | Apache-2.0, `licenses/fireredvad-Apache-2.0.txt` | The model that finds a song's vocals (`pretrained_models/onnx_models/fireredvad_aed.onnx`, unchanged); ships in the app |
| [ONNX Runtime](https://github.com/microsoft/onnxruntime) | MIT, `licenses/onnxruntime-MIT.txt` | Runs both models |
| [Essentia](https://github.com/MTG/essentia) | AGPL-3.0 | The method that finds a song's key |
| [Prism](https://github.com/Yigder/Prism) | GPL-3.0 | Adapted code: canvas from music videos, checking word times in lyrics, matching Spotify songs, and closing the database safely |
| [YouLyPlus](https://github.com/ibratabian17/YouLyPlus) by Ibra Al Tabian, its versions before 2026-11-23 | MIT, `licenses/YouLyPlus-MIT.txt` | Adapted code: the sides of singers in lyrics |
| [Coil](https://github.com/coil-kt/coil) | Apache-2.0, `licenses/coil-Apache-2.0.txt` | Adapted code: shrinking small covers on the PC |
| [smbj](https://github.com/hierynomus/smbj) | Apache-2.0, `licenses/smbj-Apache-2.0.txt` | Reads Windows shares |
| [mbassador](https://github.com/bennidi/mbassador) by Benjamin Diedrichsen | MIT, `licenses/mbassador-MIT.txt` | Used by smbj |
| [Jellyfin Kotlin SDK](https://github.com/jellyfin/jellyfin-sdk-kotlin) | LGPL-3.0, `licenses/jellyfin-sdk-LGPL-3.0.txt` | Talks to Jellyfin servers |

## In the PC app

Its licence texts are in the package's `licenses` folder. In the source they are in `licenses` and `desktopRust/packaging/licenses`.

| Work | Licence | Used for |
|---|---|---|
| [GPUI](https://github.com/maxrave-dev/gpui), SimpMusic's fork of the one from [Zed](https://github.com/zed-industries/zed) | Apache-2.0, `GPUI-Apache-2.0.txt` and `GPUI-NOTICE.txt` | Draws the window |
| The other Rust libraries | Each its own, listed with their texts in `Rust-libraries.txt` | Built into the window's program |
| [Poppins](https://github.com/itfoundry/Poppins) and [Space Mono](https://github.com/googlefonts/spacemono) | OFL-1.1, `Fonts-OFL-1.1.txt` | The app's fonts |
| [Twemoji](https://github.com/twitter/twemoji), from the font [Twemoji Mozilla](https://github.com/mozilla/twemoji-colr) | CC BY 4.0, the font's code Apache-2.0, `Twemoji-Flags.txt` | The country flags |
| libmpv: [mpv](https://github.com/mpv-player/mpv/tree/304426c39) with [FFmpeg](https://github.com/FFmpeg/FFmpeg/tree/2576e0943) and other libraries inside, built by [shinchiro](https://github.com/shinchiro/mpv-winbuild-cmake) | GPL-3.0, see `LICENSE`: mpv is GPL-2.0 or later, and this FFmpeg is built with its GPL and version 3 parts | Plays music and videos. `libmpv-2.dll` is unchanged. The links lead to its source and to the scripts that build it, which name the source of every library inside |
| [Eclipse Temurin](https://github.com/adoptium/temurin-build), a build of [OpenJDK](https://github.com/openjdk/jdk21u) | GPL-2.0 with the Classpath Exception, texts in `runtime/legal` | Runs the app's server |

Our files with code adapted from Metrolist, Prism, YouLyPlus or Coil say so beside that code.
