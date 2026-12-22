# changelog

all notable changes to bunko, newest first.

## 1.2.2

updates in place over 1.2.1; your settings carry over. needs android 8.0 or newer.

### new

- **bunko for desktop.** your library on linux and windows, with the same progress and per-entry options.
- **sync.** more → sync sets up your server's syncyomi sync and starts one (#15).
- **page number.** the reader can show the current and total pages. turn it on in settings → reader (#14).
- **cache limits.** settings → advanced sets how much space covers and chapter pages may take. cached chapters also open when their source is down (#12).
- **stop a library update.** the library menu can end one when a source never answers.

### fixed

- **simple login.** signing in works again, also on suwayomi 2.4.2372 and newer.
- **backups and extension files.** restoring a backup and installing an `.apk` or `.jar` work again.
- **webtoon reader.** it no longer freezes after a few long chapters (#13).
- **reader position.** the reader reopens on the right page after android closes it, and no longer marks the chapter as read.
- **battery.** no connection stays open in the background unless the server is downloading or updating.
- **error screens.** messages are centered above the bottom bar (#10, thanks to @radwire for #11).

## 1.2.1

updates in place over 1.2.0.

### fixed

- **delete after reading.** the chapter you finish is removed from the server as soon as you leave the reader, not a while later.
- **chapters you scroll past** count as read, even if the last page flew by.
- **reader jumps.** scrolling while a chapter is loading no longer slides you back through earlier chapters or drops you at the end of the next one.

## 1.2.0

updates in place over 1.1.3.

### new

- **recent releases.** schedule → recent shows when each title in your library last got a chapter, and which have gone quiet, so a source that stopped working stands out.
- **delete after reading.** server downloads can be removed once you finish a chapter. turn it on in settings → library.
- **compare before migrating.** the migrate dialog shows chapter counts and last uploads for both entries.
- **batch migration.** migrate many titles at once, from the library or browse → migrate.
- **duplicate and missing source warnings.** adding a title you already have from another source, or opening one whose extension is gone, offers to migrate.
- **new category from the picker.** every category popup can create one.

### fixed

- **library category edits** no longer drop titles from categories you didn't re-tick.
- **reader menu.** next and previous chapter no longer jump back.
- **webtoon reader.** scrolling between chapters keeps your place.
- **backup restore** reports failures instead of saying "done" right away.

### polish

- **theme colours.** screen titles and cover titles follow your theme.

## 1.1.3

updates in place over 1.1.2.

### new

- **migration.** move a title to another source from the entry's ⋮ menu, or from browse → migrate, which lists your library by source. read chapters, bookmarks, categories and trackers come along. migrate replaces the old entry, copy keeps both.
- **hide continue reading.** library → display, or settings → library, turns the floating card off.
- **formatted descriptions.** bold, italics, lists, headings and links in entry descriptions now render properly.

### fixed

- **sharp manhwa pages.** tall webtoon strips load at full resolution instead of blurry.
- **chapter swipes.** swiping into the next chapter starts on its first page.
- **download queue.** each chapter shows once, with its real progress.
- **download ring.** the progress ring fills in the entry's accent colour.
- **extensions.** only the one you install shows a spinner, and its sources appear in the sources tab right away.

## 1.1.2

updates in place over 1.1.1.

### fixed

- **force-fit width in the webtoon reader.** with force-fit on and max width unrestricted, every page now fills the screen width, not just the first.
- **auto-scroll.** tapping the screen while it runs no longer freezes the app. a tap now pauses it.

## 1.1.1

updates in place over 1.1.0.

### fixed

- **trackers auto update progress.** finishing a chapter, or marking chapters read by hand, now moves anilist, myanimelist and other trackers forward on their own. trackers only ever move forward, and a tracker that's down never blocks your progress.
- **entry filters work.** filter, sort and display in an entry's chapter sheet now apply as you tap. taps made while they were broken were still saved, so if a title suddenly shows fewer chapters than expected, reset it from the ⋮ menu in that sheet.
- **source on the entry screen.** the entry header shows which source a title comes from, next to its status.

## 1.1.0

updates in place over 1.0.0; your settings carry over untouched.

### new

- **statistics.** more → statistics shows library, chapter and tracker totals in one place, including how many entries the server will actually include in a global update.
- **status banners.** "offline", "downloaded only" and "incognito mode" now sit under the status bar on every screen. offline waits 1.5 s before appearing, so a momentary hiccup doesn't flash at you.
- **more ways to filter and sort.** filters: started, bookmarked. sorts: last read, latest uploaded chapter, latest fetched chapter, last update check, total chapters, downloaded chapters.
- **pinned global search.** all / pinned chips, for when you only care about the sources you pinned.
- **`.apk` and `.jar` extensions.** the file picker accepts both.
- **port auto-detection.** leave the port empty and bunko finds it on save. an explicit port, in the field or in the url, always wins.

### faster

- **cache-first loading.** the library and entry screens paint from a local cache and then catch up with the server. a failed refresh after a cache hit stays quiet.
- **schedule remembers anilist.** release statuses are kept for six hours, so reopening the tab no longer waits on anilist. pull-to-refresh skips the cache.

### polish

- **skeletons instead of spinners** on first loads for the library, entry, source browse, sources list and extensions.
- **continue reading** is a floating card above the bottom navigation. it collapses while you scroll and hides during selection and search.
- **animated bottom navigation icons**, plus smoother transitions and press feedback across lists.
- **truthful connection errors.** if both the primary and the fallback url fail, you see both messages; a missing password reads as "unauthorized" instead of a vague network error.
- **tab counts** only count titles actually in your library, and the last category you used is restored.

## 1.0.0

the first release. server-first suwayomi client: graphql, jetpack compose, dual-origin urls, per-entry filters, dynamic accents, offline chapters, trackers.
