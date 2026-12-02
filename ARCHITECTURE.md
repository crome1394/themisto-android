# Architecture

One Gradle module, Kotlin and Jetpack Compose, about 4,000 lines. Dependencies are limited to Media3
(playback, session, Android Auto), Room, WorkManager, OkHttp and Coil.

```
 screens (ui/) ──flows──▶ Room database ◀── RefreshWorker, DownloadWorker (work/)
      │                        ▲   │
 MediaController               │   └──▶ widget (widget/)
      ▼                        │
 PlaybackService (play/) ──────┘ ◀── Android Auto, Bluetooth, notification
```

The database is the only shared state. Screens watch it, workers and the player write to it.

| Package | Job | Start reading at |
|---|---|---|
| `data` | Tables, feed parsing, OPML, icons, rules, all actions | `Repo.kt` |
| `work` | Periodic refresh and downloads | `Work.kt` |
| `play` | Player service, media library, controller | `PlaybackService.kt` |
| `widget` | Home screen widget and its settings | `PlayerWidget.kt` |
| `ui` | Screens | `Root.kt` |

## Decisions

| Decision | Reason |
|---|---|
| The player holds one episode; the queue is read from the database when it ends | Reordering never has to be mirrored into the player |
| Grouping and sorting are one pure function, `Group.order`, used by the screen, widget, car and "next" | It always plays in the order shown |
| Every feed has one icon file on the phone | The grid, widget, notification and car draw without network; the car can only load `content://` art |
| Headset and wheel "next" skip within the episode | A stray press never drops an episode |
| Video decoding stops when no video surface is visible | Screen-off video costs about what audio does |
| Show notes sit in their own table | Lists never load them |
| Widgets use plain RemoteViews and redraw on change, or every 15 s while playing | No polling, no service |
| Palettes are mixed from a few colors, with a contrast test over all of them | Every theme stays readable |
| The player is drawn over the screen it came from | Swiping it down reveals the app, not a blank |
| Video draws to Themisto's own SurfaceView, which takes the player again 300 ms after its surface is ready | When layouts switch, the old view could let go just after the new one took over, leaving the picture black |
| Pins sort before grouping, inside the same `Group.order` | Pinned episodes are first everywhere, including what plays next |
| Marking played by swipe deletes the file only after Undo expires | Undo can always restore it |
| Swipes need 40% of the width and ignore flicks | Scrolling never triggers one |

## Downloads

Each step is an SQL update conditional on the state before it, so a cancel always wins over a worker
that is still stopping.

```
NONE ─▶ WAITING ─▶ RUNNING ─▶ DONE      leaves the inbox, joins the queue
          ▲  │        │
          │  └────────┼──────▶ CANCELED ┐
          │           └──────▶ FAILED   ┤ in the inbox, .part file kept
          └───── restart (HTTP Range) ──┘
```

A lock per episode makes a restarted worker wait for the canceled one to finish.

## Battery

- Refresh is one WorkManager job, skipped on low battery, using ETag and Last-Modified.
- Audio offload is requested, so a supporting phone decodes while its main processor sleeps.
- The player clock runs only while the player screen is in front.
- Nothing runs when nothing is playing, refreshing or downloading.

## Security

- Feed logins are sent only to the feed's own origin; OkHttp drops them on redirects to another host.
- Cloud backup is allowed only when it is encrypted on the phone, because the database holds logins.
- The playback service is exported, as Android Auto requires; other media apps can browse titles.
- `ArtProvider` is exported and read-only, and serves icons by number, never by path.
- Plain HTTP is allowed because many feeds still use it.
