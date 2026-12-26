<div align="center">
<img src="fastlane/metadata/android/en-US/images/icon.png" width="112" alt="DUMusic icon">

# DUMusic

A YouTube Music player for Android and Windows that also plays your own music and mixes songs on the beat.

**Based on [SimpMusic by maxrave-dev](https://github.com/maxrave-dev/SimpMusic)**
</div>

DUMusic is a changed version of SimpMusic. It keeps SimpMusic's player and look, and adds the features below. SimpMusic's developer does not make or support it, so please report problems here and not there.

It has its own app ID, so you can install it next to SimpMusic.

## What it adds

**Mixing**
- "Mix on the beat" lines up the beats of two songs and blends them, with loops, filters and tempo changes where they fit.
- See the planned mix for the next songs, change it, preview it and lock it.
- Reorder the coming songs so they mix better, and undo it.
- Import a Spotify mix export, or save your own mixes to a file.
- Songs are analysed on your device. Both models ship inside the app.

**Your own music**
- From a server: Navidrome or another Subsonic server, Jellyfin, Emby or Plex.
- From folders: WebDAV, SMB, or files on the device.
- Your sources appear on Home, in Library and in Search. You choose their order on Home.
- With Navidrome: hearts, play reports, lyrics, internet radio, offline copies, and continuing a queue on your other device.

**Sound**
- Addons can supply lossless or hi-res copies of a song. A song may start on YouTube and move to the better copy while it plays. DUMusic ships without any addon.
- Lossless downloads with tags, cover and lyrics.
- Dolby Atmos on phones that can decode it, and surround or Dolby passthrough on Windows. Both are off until you turn them on.

**Spotify, lyrics and artwork**
- Open Spotify playlists, import your Spotify history, and sync playlists and likes both ways. Sync needs your own Spotify developer app.
- Musixmatch and PaxSenix lyrics, duet sides, and a lyrics offset per song or Bluetooth device.
- Looping clips cut from a song's music video, chosen per song.

**Queue**
- Put a queue aside and return to the same second.
- Undo the last change to the queue.

Everything else, such as the equalizer, sleep timer, widgets, Listen Together and Android Auto, comes from SimpMusic.

## Install

Get the files from [Releases](../../releases).

| Device | File |
|---|---|
| Android 8 or newer | `DUMusic-arm64-v8a.apk` for nearly every phone, `DUMusic-universal.apk` if you are not sure |
| Windows, 64-bit | `DUMusic-…-portable.zip`: unzip it anywhere and start `DUMusic.exe` |

The Windows app keeps its data in its own folder. Move the folder and your settings move with it.

There are no iOS, macOS or Linux builds.

## Good to know

- DUMusic reads YouTube Music through the same private interface as its website. When YouTube changes something, playback can stop until the app is updated.
- The two-way Spotify sync does not carry removals over unless you turn that on.
- Jellyfin, Emby, Plex and Spotify sync are new. Keep a backup of playlists you care about.

## Privacy

We collect nothing, and the app sends no crash reports. It contacts the services you use: YouTube Music, your lyrics sources, and any server, addon or account you add. "Use Apple Music's beats" sends a song's title and artist to Apple. The Android app contains Google's Cast library, for playing on Cast devices.

## Build

You need JDK 21 and the Android SDK.

```bash
./gradlew :androidApp:assembleRelease
```

[FORK.md](FORK.md) lists our modules and every SimpMusic file we changed. The portable Windows app is put together by `fork/portable/windows/make-portable.ps1`. GitHub builds both apps from `.github/workflows/build.yml`.

## Credits

- [SimpMusic](https://github.com/maxrave-dev/SimpMusic) by maxrave-dev and its contributors: the app this one is built on
- [Metrolist](https://github.com/MetrolistGroup/Metrolist): the library that finds YouTube's audio, and some smaller pieces of code
- [AutoMix](https://github.com/heydavidf/automix) by heydavidf: the base of "Mix on the beat"
- [Beat This!](https://github.com/CPJKU/beat_this) and [FireRedVAD](https://github.com/FireRedTeam/FireRedVAD): the models for beats and vocals
- [Prism](https://github.com/Yigder/Prism): parts of the canvas, lyrics, Spotify matching and database code, and finding where a song's outro starts

The full list with licences is in [NOTICES.md](NOTICES.md).

## Licence

GPL-3.0 with SimpMusic's additional terms, see [LICENSE](LICENSE). The parts that come from AutoMix are under AGPL-3.0, see [licenses/AGPL-3.0.txt](licenses/AGPL-3.0.txt).

DUMusic is not affiliated with YouTube, Google, Spotify or Apple.
