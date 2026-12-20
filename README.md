# Themisto

<img src="docs/icon.svg" width="96" align="right" alt="">

Named for the sea nymph, and the small moon of Jupiter. A small, quiet podcast player for Android. It subscribes to RSS feeds, plays audio and video, works in
Android Auto, and leaves out the rest. No account, no ads, no tracking.

![Android 10+](https://img.shields.io/badge/Android-10%2B-3ddc84)
![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7f52ff)
![Android Auto](https://img.shields.io/badge/Android%20Auto-yes-12557d)
![License: MIT](https://img.shields.io/badge/license-MIT-blue)

| Podcasts | Inbox | Queue | Player |
|---|---|---|---|
| ![Podcast grid](docs/images/podcasts.png) | ![Inbox grouped by podcast, one pinned](docs/images/inbox.png) | ![Queue](docs/images/queue.png) | ![Player with speed buttons and ruler](docs/images/player.png) |

| Dark | Auto-download by host | Widgets | Pop-up player |
|---|---|---|---|
| ![Dark mode](docs/images/dark.png) | ![Auto-download rules](docs/images/auto-download.png) | ![Player widget and one-row pop-up widget](docs/images/widget.png) | ![Player controls over the home screen](docs/images/popup.png) |

More in the [screenshot gallery](docs/screenshots.md).

## Features

| | |
|---|---|
| **Grid** | Feed icons, arranged by name or by hand. Pick a picture or symbol for a feed that has no icon. |
| **Pins** | Keep chosen podcasts at the top of the inbox or queue. |
| **Inbox** | New episodes wait here. A canceled or failed download stays, ready to restart where it stopped. Hold to select several and act on them together. |
| **Queue** | Hold and drag to reorder, or hold to select several and remove, delete or mark them at once. Group by podcast or date, sort by date, title, or newest day with titles A–Z; it plays in the order shown. |
| **Folders** | Your own music, lectures or episodes from a folder on the phone, under one tile. Collapse subfolders to skip them; repeat starts over. MP3, FLAC, M4A, OGG, Opus. |
| **Auto-download** | Every episode, or only those that mention a host or phrase, with a live preview. Keep the last N days: all of them download, older ones leave the queue. |
| **Playback** | 0.5× to 3×, a seek bar with percent marks, sleep timer, skip intro and outro. Previous goes back to the episode you were on. |
| **Video** | Double-tap for full screen. Keeps playing with the screen off. |
| **Gestures** | Swipe actions you choose, swipe between tabs, pull to refresh, swipe the player down and the mini player up. |
| **Themes** | Nine choices, each light and dark, plus pure black. |
| **Widget** | Transparency, colors, text size, buttons and queue, set for each widget. A one-row pop-up widget opens the player's controls over the home screen, for this phone or a television. |
| **Car** | Browse, search and voice in Android Auto. |
| **TV remote** | Work [Themisto for Android TV](https://github.com/crome1394/themisto-androidtv) from the phone: its queue and inbox, a player like the phone's, and sending it your podcasts. Local network only. |
| **Yours** | OPML in and out, saved episodes, logins for private feeds. |

## Quick start

```sh
./gradlew :app:assemblePreview
adb install app/build/outputs/apk/preview/app-preview.apk
```

Then open **+**, and search, paste a feed address, or import an OPML file from another app.

## Documents

| Document | About |
|---|---|
| [Screenshots](docs/screenshots.md) | Every screen, light and dark |
| [User guide](docs/guide.md) | Inbox, queue, downloads, gestures and settings |
| [Auto-download rules](docs/auto-download.md) | Picking episodes by host or phrase |
| [Widget](docs/widget.md) | Placing and customizing it |
| [Android Auto](docs/android-auto.md) | Setup, including sideloaded installs |
| [Building](docs/building.md) | Build, test, sign and release |
| [Architecture](ARCHITECTURE.md) | How the app is put together and why |
| [Privacy](PRIVACY.md) | What leaves the phone |
| [Contributing](CONTRIBUTING.md) | Reporting bugs and sending changes |
| [Changelog](CHANGELOG.md) | What changed |

## License

[MIT](LICENSE)
