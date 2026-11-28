# Audiobooks — folder-based audiobook player for Android

Each folder of audio files is a book. An image file in that folder is used as the cover.
Your headphone button pauses and continues playback.

## Features

- **Folder = book.** Pick one library folder. Every folder inside it (at any depth) that
  contains audio files becomes a book. Its files play in natural order, so `2.mp3` comes
  before `10.mp3`.
- **Multi-disc books.** If a folder contains `CD1`, `CD2`… (also `Disc 1`, `Part 1`,
  `Диск 1`, `Частина 1`, `Том 1`), all its discs are joined into one book.
- **Cover from the folder.** An image whose name contains `cover`, `folder`, `front`,
  `album` or `art` is used first. Otherwise any image in the folder is used, then the
  picture embedded in the first audio file.
- **Headphone button.** A single press on wired or Bluetooth headphones pauses or
  continues. Next and previous buttons switch files. A double press on a one-button
  wired headset skips to the next file. Pressing play also continues the last book
  after the app was closed.
- **Pauses when headphones are unplugged**, and for calls and other apps' audio.
- **Remembers your place** in every book, saving every 5 seconds and on pause.
- Lock-screen and notification controls, 30-second back and forward, a chapter list,
  and playback speed from 0.75× to 2.5×.

Formats: MP3, M4A/M4B, AAC, OGG, Opus, FLAC, WAV (anything ExoPlayer can play).

Example layout:

```
Audiobooks/                 ← choose this folder in the app
├── Dune/
│   ├── cover.jpg
│   ├── 01.mp3
│   └── 02.mp3
└── Tolkien/
    └── The Hobbit/
        ├── folder.png
        ├── CD1/ 01.mp3 …
        └── CD2/ 01.mp3 …
```

Android doesn't let apps pick the storage root or the `Download` folder itself, so use
a folder such as `Audiobooks`.

## Code map

| File | What it does |
|---|---|
| `LibraryScanner.kt` | Walks the chosen folders (Storage Access Framework), builds books, picks covers |
| `LibraryStore.kt` | Saved library folders and a cached scan, so the shelf opens instantly |
| `PlaybackService.kt` | ExoPlayer and MediaSession: headset buttons, notification, resuming, saving progress |
| `PlayerBridge.kt` | Turns a book into a playlist, starts it at the saved position |
| `MainActivity.kt` | The shelf grid and the mini player |
| `PlayerActivity.kt` | The player screen |
| `CoverLoader.kt` | Loads and caches cover images |

Tech: Kotlin, AndroidX Media3 1.5.1 (ExoPlayer and session), Material 3, minSdk 24,
targetSdk 35.
