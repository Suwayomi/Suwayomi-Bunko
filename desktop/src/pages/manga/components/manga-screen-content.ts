import type { Chapter, Manga } from "../../../api/bindings";
import { bottomAction } from "../../../components/bottom-action-bar";
import { openCategorySelectDialog } from "../../../components/category-select-dialog";
import { openDialog } from "../../../components/dialog";
import { popupMenu } from "../../../components/popup-menu";
import { emptyState } from "../../../components/empty-state";
import { t, tn } from "../../../i18n";
import { withShortcut } from "../../../state/key-bindings";
import { store } from "../../../state/store";
import { el } from "../../../utils/dom";
import { icon } from "../../../utils/icons";
import { FrameBatch } from "../../../utils/frame-batch";
import { keyedNode, patchKeyed, resetKeyed } from "../../../utils/keyed";
import { openDuplicateMangaDialog } from "../../migration/components/duplicate-manga-dialog";
import type { ChapterOptions, MangaPart, MangaScreenViewModel } from "../view-model";
import { chapterItem, chapterVersion, syncChapterItem, type ChapterDownload } from "./chapter-item";
import { coverAccentTheme } from "./cover-accent";
import { openChapterSettingsSheet } from "./chapter-settings-sheet";
import { openTrackingSheet } from "../tracking/tracking-sheet";
import { chapterHeader, mangaItem, missingChaptersRow } from "./manga-menu";
import { chapterListSkeleton, mangaScreenSkeleton } from "./manga-screen-skeleton";
import { connectionErrorState } from "../../../components/connection-error";
import { selectionToolbar } from "../../../components/selection";

const TITLE_FADE_PX = 220;

type Row = { kind: "chapter"; chapter: Chapter } | { kind: "gap"; after: Chapter; count: number };

function showsGaps(o: ChapterOptions): boolean {
  return (o.sort === "SOURCE" || o.sort === "NUMBER") && o.unread === "IGNORED" && o.downloaded === "IGNORED" && o.bookmarked === "IGNORED";
}

const numberOf = (c: Chapter): number => c.chapter_number ?? -1;

function chapterGap(higher: Chapter, lower: Chapter): number {
  if (numberOf(higher) < 0 || numberOf(lower) < 0) return 0;
  return Math.max(0, Math.trunc(numberOf(higher)) - Math.trunc(numberOf(lower)) - 1);
}

function gapBetween(previous: Chapter, current: Chapter): number {
  return numberOf(previous) >= numberOf(current) ? chapterGap(previous, current) : chapterGap(current, previous);
}

function rows(chapters: Chapter[], options: ChapterOptions): Row[] {
  const gaps = showsGaps(options);
  const out: Row[] = [];
  chapters.forEach((chapter, index) => {
    const count = gaps && index > 0 ? gapBetween(chapters[index - 1], chapter) : 0;
    if (count > 0) out.push({ kind: "gap", after: chapter, count });
    out.push({ kind: "chapter", chapter });
  });
  return out;
}

function mangaVersion(manga: Manga, busy: boolean, tracked: number): string {
  return JSON.stringify([manga.title, manga.thumbnail_url, manga.thumbnail_url_last_fetched, manga.author, manga.artist, manga.status, manga.description, manga.genre, manga.in_library, manga.source?.display_name, manga.real_url, busy, tracked]);
}

export function mangaScreenContent(host: HTMLElement, vm: MangaScreenViewModel): void {
  const toolbarHost = el("header", { class: "toolbar manga-toolbar" });
  const headerHost = el("div", { class: "manga-header-host" });
  const chapterHeaderHost = el("div");
  const list = el("div", { class: "chapter-list", role: "list" });
  const scroll = el("div", { class: "page-scroll manga-scroll" }, headerHost, chapterHeaderHost, list);
  const fab = el("button", { class: "fab", hidden: true });
  const bottomBar = el("div", { class: "bottom-action-bar", hidden: true, role: "toolbar" });
  const screen = el("div", { class: "manga-screen" }, toolbarHost, scroll, fab, bottomBar);
  host.append(screen);
  const onCoverBitmap = coverAccentTheme(screen, vm.mangaId);

  let headerVersion = "";
  let favoriteBusy = false;

  const openReader = (chapter: Chapter) => {
    store.navigate("reader", { mangaId: String(chapter.manga_id), chapterId: String(chapter.id) });
  };

  vm.chooseCategories = () => {
    if (!host.isConnected) return;
    openCategorySelectDialog(
      vm.categories,
      vm.mangaCategories,
      (name) => vm.createCategory(name),
      (chosen, old) => void vm.addFavorite(chosen, old),
    );
  };

  const migrate = () => {
    const manga = vm.manga;
    if (manga) store.navigate("migration-search", { mangaId: String(manga.id), title: manga.title });
  };
  vm.showDuplicates = (duplicates) => {
    const manga = vm.manga;
    if (!manga || !host.isConnected) return;
    openDuplicateMangaDialog(manga.title, duplicates, {
      onAddAnyway: () => vm.addAnyway(),
      onMigrate: (duplicate) => store.navigate("migration-search", { mangaId: String(duplicate.id), title: duplicate.title, targetId: String(manga.id) }),
      onOpen: (duplicate) => store.navigate("manga", { mangaId: String(duplicate.id) }),
    });
  };
  vm.promptSourceMissing = () => {
    const manga = vm.manga;
    if (!manga || !host.isConnected) return;
    openDialog({
      title: t("Source not installed"),
      body: [el("p", {}, t("{title}'s source isn't installed anymore, so it can't be updated or read online. Migrate it to another source?", { title: manga.title }))],
      confirm: { label: t("Migrate"), onClick: migrate },
      dismissText: t("Not now"),
    });
  };

  const onChapterClick = (chapter: Chapter, ev: MouseEvent) => {
    if (!vm.selection.click(chapter.id, ev)) openReader(chapter);
  };
  const onChapterContextMenu = (chapter: Chapter, ev: MouseEvent) => {
    ev.preventDefault();
    vm.longPressChapter(chapter.id);
  };
  const handlers = {
    onClick: onChapterClick,
    onContextMenu: onChapterContextMenu,
    onClickDownload: (chapter: Chapter) => vm.downloadChapter(chapter.id),
    onClickStop: (chapter: Chapter) => vm.stopDownloadingChapter(chapter.id),
    onClickDelete: (chapter: Chapter) => vm.deleteDownload(chapter.id),
    onSaveOffline: (chapter: Chapter) => vm.saveOffline(chapter.id),
    onRemoveOffline: (chapter: Chapter) => vm.removeOffline(chapter.id),
  };

  const confirmDeleteDownloads = () => {
    const count = vm.selectedChapters.filter((c) => vm.downloadState(c) === "Downloaded").length;
    openDialog({
      body: [tn("Delete the server download of {n} chapter?", "Delete the server downloads of {n} chapters?", count)],
      confirm: { label: t("Delete"), onClick: () => vm.deleteDownload(null) },
      dismissText: t("Cancel"),
    });
  };

  const downloadMenu = () => {
    const button = el("button", { class: "icon-btn", title: t("Download"), "aria-label": t("Download") }, icon("download"));
    return popupMenu(button, () => [
      [t("Next chapter"), () => vm.downloadNext(1)],
      [t("Next 5 chapters"), () => vm.downloadNext(5)],
      [t("Next 10 chapters"), () => vm.downloadNext(10)],
      [t("Unread"), () => vm.downloadUnread()],
      [t("All"), () => vm.downloadAll()],
      [t("Save next 5 unread to this computer"), () => vm.saveUnreadOffline(5)],
      [t("Save next 10 unread to this computer"), () => vm.saveUnreadOffline(10)],
      [t("Save all unread to this computer"), () => vm.saveUnreadOffline(null)],
    ]).anchor;
  };

  const overflowMenu = () => {
    const button = el("button", { class: "icon-btn", title: t("More actions"), "aria-label": t("More actions") }, icon("moreVert"));
    return popupMenu(button, () => [[t("Migrate"), migrate]]).anchor;
  };

  const title = el("h1", { class: "toolbar-title manga-toolbar-title" });
  const refreshButton = el(
    "button",
    { class: "icon-btn", title: withShortcut(t("Refresh"), "refresh"), "aria-label": t("Refresh"), onClick: () => void vm.refreshManga() },
    icon("refresh"),
  );
  const toolbarActions = el("div", { class: "toolbar-actions" }, refreshButton);
  const regularToolbar = [
    el("button", { class: "icon-btn", title: t("Back"), "aria-label": t("Back"), onClick: () => store.goBack() }, icon("back")),
    el("div", { class: "toolbar-heading" }, title),
    toolbarActions,
  ];
  let selecting: boolean | null = null;
  let menus = false;

  function drawToolbar(): void {
    if (vm.inActionMode) {
      selecting = true;
      selectionToolbar(vm.selection, undefined, toolbarHost);
      return;
    }
    if (selecting !== false) {
      selecting = false;
      toolbarHost.classList.remove("action-mode");
      toolbarHost.replaceChildren(...regularToolbar);
    }
    const manga = vm.manga;
    title.textContent = manga?.title ?? "";
    refreshButton.classList.toggle("spinning", vm.isRefreshing);
    refreshButton.disabled = vm.isLoading || vm.isRefreshing;
    if (manga && !menus) {
      menus = true;
      toolbarActions.append(downloadMenu(), overflowMenu());
    }
  }

  function drawHeader(): void {
    const manga = vm.manga;
    if (!manga) {
      headerVersion = "";
      chapterHeaderVersion = "";
      chapterHeaderHost.replaceChildren();
      resetKeyed(list);
      list.replaceChildren();
      headerHost.replaceChildren(vm.isLoading ? mangaScreenSkeleton() : connectionErrorState(vm.mangaError, () => vm.start(), t("Failed to load manga")));
      return;
    }
    const version = mangaVersion(manga, favoriteBusy, vm.tracking.activeCount);
    if (version === headerVersion) return;
    headerVersion = version;
    headerHost.replaceChildren(
      mangaItem(manga, {
        favoriteBusy,
        onCoverBitmap: () => onCoverBitmap(manga),
        onToggleFavorite: () => {
          favoriteBusy = true;
          vm.toggleFavorite();
          window.setTimeout(() => ((favoriteBusy = false), batch.mark("manga")), 400);
        },
        onEditCategories: () => vm.chooseCategories?.(),
        trackedCount: vm.tracking.activeCount,
        onOpenTracking: () => {
          void vm.tracking.load();
          openTrackingSheet(vm.tracking, manga.title, () => store.navigate("settings-tracking"));
        },
      }),
    );
  }

  let chapterHeaderVersion = "";
  function drawChapterHeader(): void {
    const header = {
      shownCount: vm.displayChapters.length,
      totalCount: vm.chapters.length,
      missingCount: vm.view.missing_chapter_count,
      customised: vm.chapterOptionsCustomised,
      enabled: !vm.inActionMode,
    };
    const version = Object.values(header).join("|");
    if (version === chapterHeaderVersion) return;
    chapterHeaderVersion = version;
    chapterHeaderHost.replaceChildren(chapterHeader({ ...header, onOpenSettings: () => openChapterSettingsSheet(vm) }));
  }

  const download = (chapter: Chapter): ChapterDownload => ({ state: vm.downloadState(chapter), item: vm.downloadItem(chapter.id), offline: vm.offlineState(chapter.id) });

  function drawChapters(): void {
    if (!vm.manga) return;
    if (vm.chapters.length === 0) {
      chapterHeaderVersion = "";
      chapterHeaderHost.replaceChildren();
      resetKeyed(list);
      if (vm.loadingChapters) list.replaceChildren(chapterListSkeleton());
      else list.replaceChildren(emptyState({ message: t("No chapters found"), action: { label: t("Retry"), onClick: () => void vm.loadChapters() } }));
      return;
    }
    drawChapterHeader();
    if (list.firstElementChild && !list.firstElementChild.matches(".chapter-item, .missing-row")) {
      list.replaceChildren();
      resetKeyed(list);
    }
    const options = vm.chapterOptions;
    patchKeyed(
      list,
      rows(vm.displayChapters, options),
      (row) => (row.kind === "gap" ? `gap-${row.after.id}` : String(row.chapter.id)),
      (row) => (row.kind === "gap" ? String(row.count) : chapterVersion(row.chapter, options.display, download(row.chapter))),
      (row) => (row.kind === "gap" ? missingChaptersRow(row.count) : chapterItem(row.chapter, options.display, vm.selection.has(row.chapter.id), download(row.chapter), handlers)),
      (row, node) => row.kind === "chapter" && syncChapterItem(node, vm.selection.has(row.chapter.id), download(row.chapter)),
    );
  }

  function drawSelectionMarks(): void {
    if (!vm.manga) return;
    drawChapterHeader();
    for (const chapter of vm.displayChapters) {
      const row = keyedNode(list, String(chapter.id));
      if (row) syncChapterItem(row, vm.selection.has(chapter.id), download(chapter));
    }
  }

  function drawProgress(): void {
    for (const chapter of vm.displayChapters) {
      const item = vm.downloadItem(chapter.id);
      const row = item && keyedNode(list, String(chapter.id));
      if (row) syncChapterItem(row, vm.selection.has(chapter.id), download(chapter));
    }
  }

  function drawFab(): void {
    const resume = vm.resumeChapter;
    fab.hidden = !vm.manga || !resume || vm.inActionMode;
    if (!resume) return;
    const label = vm.hasStarted ? t("Resume") : t("Start");
    if (fab.title !== label) {
      fab.replaceChildren(icon("play"), el("span", { class: "fab-label" }, label));
      fab.title = label;
    }
    fab.onclick = () => openReader(resume);
  }

  function drawBottomBar(): void {
    const selected = vm.selectedChapters;
    bottomBar.hidden = selected.length === 0;
    if (selected.length === 0) return;
    bottomBar.replaceChildren(
      ...[
        selected.some((c) => !c.bookmarked) ? bottomAction("bookmarkAdd", t("Bookmark chapter"), () => vm.bookmarkChapter(null)) : null,
        selected.some((c) => c.bookmarked) ? bottomAction("bookmarkRemove", t("Unbookmark chapter"), () => vm.unBookmarkChapter(null)) : null,
        selected.some((c) => !c.read) ? bottomAction("doneAll", t("Mark as read"), () => vm.markRead(null)) : null,
        selected.some((c) => c.read) ? bottomAction("removeDone", t("Mark as unread"), () => vm.markUnread(null)) : null,
        selected.length === 1 ? bottomAction("donePrev", t("Mark previous as read"), () => vm.markPreviousRead(selected[0].index)) : null,
        selected.some((c) => vm.downloadState(c) === "NotDownloaded") ? bottomAction("download", t("Download"), () => vm.downloadChapters()) : null,
        selected.some((c) => vm.downloadState(c) === "Downloaded") ? bottomAction("trash", t("Delete"), confirmDeleteDownloads) : null,
        selected.some((c) => vm.offlineState(c.id) === null) ? bottomAction("desktop", t("Save to this computer"), () => vm.saveOffline(null)) : null,
        selected.some((c) => vm.offlineState(c.id) !== null) ? bottomAction("desktop", t("Remove from this computer"), () => vm.removeOffline(null)) : null,
      ].filter((n): n is HTMLElement => n !== null),
    );
  }

  let titleAlpha = "";
  const drawTitleAlpha = () => {
    const alpha = String(vm.inActionMode ? 1 : Math.min(1, scroll.scrollTop / TITLE_FADE_PX));
    if (alpha === titleAlpha) return;
    titleAlpha = alpha;
    toolbarHost.style.setProperty("--title-alpha", alpha);
  };

  const batch = new FrameBatch<MangaPart>((parts) => {
    if (!host.isConnected && screen.parentElement !== host) return;
    const has = (part: MangaPart) => parts.has(part);
    if (has("manga") || has("refreshing") || has("selection")) drawToolbar();
    if (has("manga") || has("tracking")) drawHeader();
    if (has("manga") || has("chapters")) drawChapters();
    else if (has("selection")) drawSelectionMarks();
    else if (has("progress")) drawProgress();
    if (has("manga") || has("chapters") || has("selection")) {
      drawFab();
      drawBottomBar();
    }
    if (has("selection")) drawTitleAlpha();
  });

  const onScroll = () => {
    drawTitleAlpha();
    fab.classList.toggle("collapsed", scroll.scrollTop > 0);
  };
  scroll.addEventListener("scroll", onScroll, { passive: true });
  onScroll();

  vm.subscribe((part) => batch.mark(part));
  batch.mark("manga", "refreshing", "chapters", "selection", "tracking");
  batch.flush();
}
