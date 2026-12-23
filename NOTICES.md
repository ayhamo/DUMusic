# Notices

MusicFork is a changed version of SimpMusic. It is not made or supported by SimpMusic's developer.

Based on SimpMusic by maxrave-dev - https://github.com/maxrave-dev/SimpMusic

## Licence

GPL-3.0 with SimpMusic's additional terms, see `LICENSE`. The parts that come from AutoMix are under AGPL-3.0, see `licenses/AGPL-3.0.txt`: the transition planner and mixer in `fork/automix`, and the players' side of it in `core/media`.

SimpMusic's own credits stay where SimpMusic has them: in its source files, in the app's Credits screen and in its list of libraries.

## Added in this fork

| Work | Licence | Used for |
|---|---|---|
| [Metrolist](https://github.com/MetrolistGroup/Metrolist) | GPL-3.0 | InnerTubeX, the library that finds YouTube's audio, and the rules for retrying and skipping |
| [AutoMix](https://github.com/heydavidf/automix) by heydavidf | AGPL-3.0 | The base of "Mix on the beat" |
| [Beat This!](https://github.com/CPJKU/beat_this) | MIT, `licenses/beat_this-MIT.txt` | The model that finds a song's beats; ships in the app |
| [Open-Unmix](https://github.com/sigsep/open-unmix-pytorch) | MIT, `licenses/open-unmix-MIT.txt` | The model that finds a song's vocals; ships in the app |
| [ONNX Runtime](https://github.com/microsoft/onnxruntime) | MIT, `licenses/onnxruntime-MIT.txt` | Runs both models |
| [Essentia](https://github.com/MTG/essentia) | AGPL-3.0 | The method that finds a song's key |

Parts are based on Prism, GPL-3.0: https://github.com/Yigder/Prism

Files that follow Metrolist or Prism say so at their top.
