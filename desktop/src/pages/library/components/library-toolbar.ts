import { el } from "../../../utils/dom";
import { icon } from "../../../utils/icons";
import { t } from "../../../i18n";
import { ipc } from "../../../api/ipc";
import { libraryUpdatesExtraInfo } from "../../../components/library-updates-extra-info";
import { popupMenu, type MenuItem } from "../../../components/popup-menu";
import { selectionToolbar } from "../../../components/selection";
import { toolbar, type Toolbar } from "../../../components/toolbar";
import { libraryUpdates } from "../../../state/library-updates";
import { store } from "../../../state/store";
import { filterActive } from "../model";
import type { LibraryScreenViewModel } from "../view-model";

interface LibraryToolbar {
  bar: Toolbar;
  selectionBar: HTMLElement;
  drawSelection(): void;
  drawSettings(): void;
}

export function libraryToolbar(host: HTMLElement, vm: LibraryScreenViewModel, actions: { openSheet: () => void; refresh: () => void }): LibraryToolbar {
  const bar = toolbar({
    title: t("Library"),
    count: null,
    subtitle: libraryUpdatesExtraInfo(host),
    search: { placeholder: t("Search library"), value: vm.query, onInput: (value) => vm.setQuery(value) },
    actions: [
      { icon: "search", label: t("Search"), shortcut: "search", onClick: () => bar.search?.open() },
      { icon: store.state.settings.on_device_only ? "downloadForOfflineFilled" : "downloadForOffline", label: t("Only series saved on this computer"), onClick: () => vm.toggleOnDeviceOnly(), active: store.state.settings.on_device_only },
      { icon: "filter", label: t("Filter, sort and display"), onClick: actions.openSheet, active: filterActive(store.state.settings) },
      { icon: "refresh", label: t("Refresh"), shortcut: "refresh", onClick: actions.refresh },
    ],
  });
  const overflow = el("button", { class: "icon-btn", title: t("More options"), "aria-label": t("More options") }, icon("moreVert"));
  bar.actions.append(
    popupMenu(overflow, () => {
      const running = libraryUpdates.value.jobs_info.is_running;
      const items: MenuItem[] = running
        ? [[t("Stop update"), () => vm.stopUpdate()]]
        : [
            [t("Update library"), () => vm.updateLibrary()],
            [t("Update this category"), () => vm.updateCategory()],
          ];
      items.push([t("Open random entry"), () => openRandom()]);
      if (libraryUpdates.value.status === "STOPPED") items.push([t("Restart library service"), () => void ipc.restartLibraryUpdates()]);
      return items;
    }).anchor,
  );
  const openRandom = () => {
    const manga = vm.randomManga();
    if (manga) store.navigate("manga", { mangaId: String(manga.id) });
  };
  const [, onDeviceButton, filterButton] = bar.buttons;
  const selectionBar = el("header", { class: "toolbar", hidden: true });

  return {
    bar,
    selectionBar,
    drawSelection() {
      const selecting = vm.selection.active;
      bar.root.hidden = selecting;
      selectionBar.hidden = !selecting;
      if (selecting) selectionToolbar(vm.selection, undefined, selectionBar);
      else selectionBar.replaceChildren();
    },
    drawSettings() {
      const s = store.state.settings;
      onDeviceButton.classList.toggle("active", s.on_device_only);
      filterButton.classList.toggle("active", filterActive(s));
    },
  };
}
