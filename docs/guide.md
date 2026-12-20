# User guide

## Gestures

| Where | Gesture | Does |
|---|---|---|
| Any list | Tap | Opens show notes |
| Inbox, queue, podcast page | Hold, or tap the round icon | Selects; then tap others and act on several at once |
| Downloads, search | Hold | Menu: stream, queue, save, mark played, share |
| Inbox | Swipe right / left | Adds to queue / removes from inbox. Change in Settings |
| Podcast page, search | Swipe right / left | Adds to queue / marks played. Change in Settings |
| Queue | Hold and drag | Reorders |
| Queue | Swipe right / left | Plays / removes |
| Downloads | Swipe right / left | Adds to queue / deletes or cancels |
| Grid | Hold and drag | Rearranges. Hold and release opens the menu |
| Podcasts, Inbox | Pull down | Checks all podcasts |
| Podcast page | Pull down | Checks that podcast |
| Player, video | Swipe down | Collapses; playback goes on |
| Mini player | Swipe up / down | Shows / hides controls. Tap opens the player |
| Video | Double-tap | Full screen in any orientation, and back. Turning the phone keeps full screen; Back leaves it |
| Tab bar | Swipe sideways | Next or previous tab. Settings can make this work anywhere, which turns off episode swipes |

A swipe counts past 40% of the width; a quick flick does nothing. Undo is offered where something would be lost.

## Inbox

A new subscription puts only its latest episode here. An episode leaves the inbox when you play it,
queue it, finish downloading it, mark it played or swipe it away. Canceling a download does not remove
it, and puts an episode here if it wasn't. The red arrow restarts from where it stopped.

## Queue

Finished downloads join the queue (Settings can turn that off). Starting an episode adds it at the top.
The filter button groups (by podcast, by date range, or by day)
and sorts (my order, newest or oldest first, newest first then A–Z, or by title A–Z or Z–A, where "Episode 9" comes before "Episode 10"). Newest first then A–Z puts the newest day first and a day's episodes in title order, for feeds that post many a day. A podcast's own page groups by date range or by day. The queue always plays as shown. Dragging switches back to my order.

Hold an episode and let go to select it, then tap others. The bar at the top selects all, removes them from the queue (with Undo), deletes their downloads (it asks first; they stay in their podcasts), marks them played, or downloads them.

## Download or save

| | |
|---|---|
| **Download** | Keeps the file for offline play. Deleted when played, if that setting is on |
| **Save** (bookmark) | Keeps the episode under Downloads, Saved. Its download isn't deleted after playing |
| **Save file to phone** | Copies a finished download anywhere on the phone, from the show notes screen |

Downloads are private to Themisto until you allow All files access from Settings, Downloads, Download
folder (Android 11 and later). Then they go to a **Themisto** folder beside Download and Documents, one
folder per podcast, named by date and title, and the ones you already had move there. A `.nomedia` file
keeps them out of music and gallery apps. Files there stay if Themisto is uninstalled.

## Folders

Add podcast, **Add a folder** turns a folder on the phone into a tile: music, lectures, or episodes
from shows without a feed. It needs All files access (Android 11 and later). Themisto reads the folder
and never changes or deletes anything in it; Remove folder only takes it out of Themisto.

| | |
|---|---|
| Order | Files at the top of the folder first, then each subfolder. By track number from the tags, then by name, where "Lecture 2" comes before "Lecture 10" |
| Subfolders | Each has a heading. Tap it to collapse it; playing through skips collapsed subfolders. Collapse all and Expand all sit above them |
| Playing | A file plays on through its folder, not the queue. Add a file to the queue to play it with your podcasts |
| Previous, next | On the player and the mini player controls for a folder's file. Previous restarts the file when it's more than 3 seconds in |
| Repeat | The button at the top. On, the folder starts over after its last file; off, it stops |
| New files | Show up when you open the folder, refresh it, or at the regular check. They stay out of the inbox unless the folder's settings say otherwise |
| Formats | MP3, FLAC, M4A, M4B, AAC, OGG, Opus, WAV, and MP4, WebM or MKV video |

Titles, artists and track numbers come from the files' tags, or the file name. Each file shows its
own cover when it has one. The folder's icon is a `cover.jpg` or `folder.jpg` in the folder, or else a
record lettered with the folder's initial, which also stands in for files without a cover.

## Podcast settings

Open a podcast and tap the sliders icon.

| Setting | Notes |
|---|---|
| Name, address, login, icon | Changing the address keeps your episodes |
| Check for new episodes, notify | Turn off a feed without unsubscribing |
| Put them in | Inbox, queue or neither |
| Automatic downloads | See [Auto-download rules](auto-download.md) |
| Keep downloads | By number (the newest N) or by age (published in the last N days). By age, with automatic downloads on, every wanted episode in the window still in the inbox or queue downloads; older ones lose their download and leave the queue but stay in the podcast. Saved and started ones stay. Checked after each download and refresh |
| Speed | Its own speed. Changing speed while it plays updates this |
| Skip at the start, at the end | For intros and outros |

To subscribe to a private feed, paste `https://user:password@host/feed`.

## Pins

Pin a podcast to keep its episodes at the top: tap the pin beside its name when grouped by podcast,
hold an episode and choose Pin, or use the podcast's settings. Inbox and queue pins are separate;
pinned episodes in the queue play first.

## Player

| Button | Podcast | Folder file |
|---|---|---|
| Previous | Back to the unfinished episode you played before this one, where you left it. Press again to come back. Greyed out when there's none | The file before. More than 3 seconds in, the start of this one |
| Rewind, forward | The seconds set in Settings, Playback | The same |
| Next | Next in the queue | The next file in the folder |

The small arrow at the bottom right collapses the player with one thumb. Settings, Playback can move it
to the left, onto the video, or turn it off. Sideways, the tabs move to a rail at the left.

## Headsets, cars and calls

| Button | Does |
|---|---|
| Play/pause or the talk button | Plays or pauses, even after the app was closed |
| Double press, or next | Skips forward |
| Previous | Skips back |

Incoming calls pause playback, which resumes when the call ends. Other apps' short sounds, such as
navigation prompts, also pause it instead of talking over it, since it's speech.

## Counts

Settings, Appearance, Show counts hides the numbers on the Inbox tab, podcast icons and headings.

## Themes

Settings, Themes: system, light or dark, and a palette. Wallpaper follows your phone's colors (Android 12+).
Pure black turns off pixels on OLED screens.

## Moving from AntennaPod

In AntennaPod: Settings, Import/Export, OPML export. In Themisto: **+**, Import OPML file. Subscriptions
move; listening positions don't.

## TV remote

The **Remote** tab, after Downloads, works Themisto on an Android TV from the phone. The phone only
sends commands and shows what the television reports; the podcasts, downloads and positions stay on the
television, and the phone connects only while the tab is open. It works on the local network only.

| | |
|---|---|
| Televisions | Each one running Themisto for TV appears as a chip above the player. The television doesn't need Themisto open |
| Pairing | The first time, the television shows a four-digit code; type it on the phone. ⋮, Forget undoes it on both |
| Lists | The television's queue and inbox, in its own order. Tap an episode and the television opens its player and plays it. Refresh reads them again |
| Player | Like the mini player: tap or swipe up for the ruler, skips, previous, next and speed; swipe down to hide them. It follows the television each second, including what its own remote does |
| Your podcasts | After pairing, the phone offers to send its podcasts to the television. Later, ⋮, Send my podcasts, or Settings, TV remote. It shows what would be added and removed first, then replaces the television's list with the phone's; folders and settings there stay |
| Widget | The regular widget can carry a TV remote button that opens this tab. When the phone is idle and a television is playing, the pop-up widget shows that episode, and its sheet works the television; chips at the top switch between This phone and the television |

