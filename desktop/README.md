# bunko for desktop

bunko for linux and windows. it shares its library, progress and per-entry options with the android app.

## screenshots

<img src="../docs/screenshots/desktop-library.jpg" alt="Library" />

| entry | reader |
| :---: | :---: |
| <img src="../docs/screenshots/desktop-entry.jpg" alt="Entry" /> | <img src="../docs/screenshots/desktop-reader.jpg" alt="Reader" /> |

## install

grab a package from [releases](https://github.com/Suwayomi/Suwayomi-Bunko/releases), tagged `desktop-v…`.

- **linux.** `.deb`, `.rpm` or `.AppImage`, x86_64.
- **windows 10 / 11.** `setup.exe`. it isn't signed, so windows warns you: more info → run anyway.

## building

needs rust 1.93+, node 22+ and the [tauri prerequisites](https://tauri.app/start/prerequisites/).

```bash
npm ci
npx tauri build
```

## license

[MPL-2.0](LICENSE). third-party material: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
