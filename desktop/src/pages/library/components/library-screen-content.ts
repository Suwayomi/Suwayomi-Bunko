import { DEFAULT_CATEGORY_ID } from "../../../api/bindings";
import { events, on } from "../../../api/ipc";
import { bottomAction } from "../../../components/bottom-action-bar";
import { openCategorySelectDialog } from "../../../components/category-select-dialog";
import { openDialog } from "../../../components/dialog";
import { gridZoom } from "../../../components/grid-zoom";
import { t, tn } from "../../../i18n";
import { matchesKey } from "../../../state/key-bindings";
import { offlineStates } from "../../../state/offline-chapters";
import { store } from "../../../state/store";
import { el } from "../../../utils/dom";
import { FrameBatch } from "../../../utils/frame-batch";
import { onWindow, whileConnected } from "../../../utils/lifecycle";
import { libraryResume } from "../library-resume";
import { openLibrarySheet } from "../sheet";
import type { LibraryPart, LibraryScreenViewModel } from "../view-model";
import { libraryPager } from "./library-pager";
import { libraryTabs } from "./library-tabs";
import { libraryToolbar } from "./library-toolbar";
import { resumeCard } from "./resume-card";

type Part = LibraryPart | "settings";

export function libraryScreenContent(host: HTMLElement, vm: LibraryScreenViewModel): void {
  const refresh = () => void vm.loadAll(true);
  const toolbar = libraryToolbar(host, vm, { openSheet: () => openLibrarySheet(), refresh });
  const tabs = libraryTabs(vm, (index) => selectTab(index));
  const pager = libraryPager(vm, toolbar.bar.count, () => openLibrarySheet());
  const resume = resumeCard((entry) =>
    store.navigate("reader", { mangaId: String(entry.chapter.manga_id), chapterId: String(entry.chapter.id) }),
  );
  const bottomBar = el("div", { class: "bottom-action-bar", role: "toolbar", hidden: true });
  host.append(el("div", { class: "library-screen" }, toolbar.bar.root, toolbar.selectionBar, tabs.root, pager.root, resume.root, bottomBar));

  const selection = vm.selection;
  const andClear = (action: (ids: ReadonlySet<number>) => void) => () => {
    action(selection.ids);
    selection.clear();
  };

  const changeCategories = async () => {
    const picked = selection.ids;
    const shared = await vm.categoriesOf(picked);
    if (shared === null || selection.ids !== picked || !host.isConnected) return;
    openCategorySelectDialog(
      vm.categories.filter((c) => c.id !== DEFAULT_CATEGORY_ID),
      shared,
      (name) => vm.createCategory(name),
      (chosen, old) => {
        vm.setMangaCategories(picked, chosen, old);
        selection.clear();
      },
    );
  };

  const confirm = (body: string, label: string, onConfirm: (ids: ReadonlySet<number>) => void) => {
    const picked = selection.ids;
    openDialog({
      body: [el("p", {}, body)],
      confirm: {
        label,
        onClick: () => {
          onConfirm(picked);
          selection.clear();
        },
      },
      dismissText: t("Cancel"),
    });
  };
  const confirmRemove = () => {
    const count = selection.size;
    confirm(tn("Remove {n} title from your library?", "Remove {n} titles from your library?", count), t("Remove"), (ids) => vm.removeManga(ids));
  };
  const confirmDeleteDownloads = () => {
    const count = selection.size;
    confirm(
      tn("Delete every download of {n} title, on the server and this computer?", "Delete every download of {n} titles, on the server and this computer?", count),
      t("Delete"),
      (ids) => void vm.deleteDownloads(ids),
    );
  };

  const drawBottomBar = () => {
    const selecting = selection.active;
    bottomBar.hidden = !selecting;
    if (!selecting) {
      bottomBar.replaceChildren();
      return;
    }
    if (bottomBar.childElementCount > 0) return;
    bottomBar.replaceChildren(
      bottomAction("doneAll", t("Mark as read"), andClear((ids) => vm.setRead(ids, true))),
      bottomAction("removeDone", t("Mark as unread"), andClear((ids) => vm.setRead(ids, false))),
      bottomAction("download", t("Download unread"), andClear((ids) => vm.downloadUnread(ids))),
      bottomAction("label", t("Categories"), () => void changeCategories()),
      bottomAction("swap", t("Migrate"), andClear((ids) => store.navigate("migration-config", { mangaIds: [...ids].join(",") }))),
      bottomAction("deleteSweep", t("Delete downloads"), confirmDeleteDownloads),
      bottomAction("trash", t("Remove from library"), confirmRemove),
    );
  };

  const drawResume = () => {
    const show = vm.load.kind === "loaded" && vm.query === "" && store.state.settings.show_continue_reading && !selection.active;
    resume.show(show ? libraryResume.latest : null);
  };

  const batch = new FrameBatch<Part>((parts) => {
    if (!host.isConnected) return;
    if (parts.has("settings")) toolbar.drawSettings();
    if (parts.has("tabs")) tabs.draw();
    if (parts.has("grid") || parts.has("settings")) pager.draw();
    else if (parts.has("search")) pager.drawSearch();
    if (parts.has("selection")) {
      toolbar.drawSelection();
      drawBottomBar();
      pager.drawSelection();
    }
    drawResume();
  });

  function selectTab(index: number): void {
    if (index === vm.selectedIndex) return;
    pager.reset();
    vm.selectTab(index);
    batch.flush();
  }

  const onKey = (ev: KeyboardEvent) => {
    if (ev.defaultPrevented) return;
    if (matchesKey(ev, "search")) {
      ev.preventDefault();
      toolbar.bar.search?.open();
    } else if (matchesKey(ev, "refresh")) {
      ev.preventDefault();
      refresh();
    } else if (matchesKey(ev, "nextTab") || matchesKey(ev, "previousTab")) {
      const shown = vm.shownCategories();
      if (shown.length < 2) return;
      ev.preventDefault();
      const step = matchesKey(ev, "previousTab") ? -1 : 1;
      selectTab((vm.selectedIndex + step + shown.length) % shown.length);
    }
  };
  const stopKeys = onWindow("keydown", onKey);

  let lastTop = pager.root.scrollTop;
  pager.root.addEventListener(
    "scroll",
    () => {
      const top = pager.root.scrollTop;
      if (top < lastTop - 1 || top <= 0) resume.setExpanded(true);
      else if (top > lastTop + 1) resume.setExpanded(false);
      lastTop = top;
    },
    { passive: true },
  );
  gridZoom(pager.root, { columns: true });
  selection.bindKeys(host);

  whileConnected(
    host,
    vm.subscribe((part) => batch.mark(part)),
    libraryResume.entry.subscribe(() => batch.mark("resume")),
    on(events.syncStatus, () => vm.syncChanged()),
    offlineStates.subscribe(() => vm.offlineChanged()),
    store.select(
      (s) => [
        s.settings.display_mode,
        s.settings.grid_size,
        s.settings.grid_columns,
        s.settings.local_badge,
        s.settings.sort_mode,
        s.settings.sort_ascending,
        s.settings.filter_downloaded,
        s.settings.filter_unread,
        s.settings.filter_completed,
        s.settings.filter_started,
        s.settings.filter_bookmarked,
        s.settings.unread_badge,
        s.settings.download_badge,
        s.settings.language_badge,
        s.settings.show_continue_reading,
      ] as const,
      () => batch.mark("settings"),
    ),
    store.select(
      (s) => [s.settings.on_device_only] as const,
      () => {
        batch.mark("settings");
        void vm.loadOnDeviceIds();
      },
    ),
    stopKeys,
    () => batch.cancel(),
  );

  batch.mark("settings", "tabs", "grid", "selection", "resume");
  batch.flush();
}
