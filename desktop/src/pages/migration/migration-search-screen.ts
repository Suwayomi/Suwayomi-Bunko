import type { Manga } from "../../api/bindings";
import { openDialog } from "../../components/dialog";
import { t } from "../../i18n";
import { changeSeq, mangaChangedSince, onMangaChanged } from "../../state/server-listeners";
import { store, type Route } from "../../state/store";
import { el } from "../../utils/dom";
import { whileConnected } from "../../utils/lifecycle";
import { globalSearchScreenContent } from "../sources/globalsearch/components/global-search-screen-content";
import { GlobalSearchViewModel } from "../sources/globalsearch/view-model";
import { migrationComparison } from "./components/migration-comparison";
import { migrationProgressDialog } from "./components/migration-progress-dialog";
import { MigrationViewModel, type MigrationOptionSetting, MIGRATION_OPTIONS } from "./migration-view-model";
import { rememberSource } from "../../state/sources";

interface Screen {
  search: GlobalSearchViewModel;
  vm: MigrationViewModel;
}

const screens = new WeakMap<Route, Screen>();

function optionRow(key: MigrationOptionSetting, label: string, hint: string | null = null): HTMLElement {
  return el(
    "label",
    { class: "check-row migration-option" },
    el("input", {
      type: "checkbox",
      checked: store.state.settings[key],
      onChange: (ev: Event) => void store.patchSettings({ [key]: (ev.target as HTMLInputElement).checked }),
    }),
    el("span", { class: "setting-text" }, el("span", { class: "setting-label" }, label), hint ? el("span", { class: "setting-hint" }, hint) : null),
  );
}

export function renderMigrationSearchPage(host: HTMLElement, params: Record<string, string>): void {
  const mangaId = Number(params.mangaId);
  const title = params.title ?? "";
  const route = store.getRoute();
  let screen = screens.get(route);
  if (!screen) {
    const targetId = params.targetId ? Number(params.targetId) : null;
    screen = { search: new GlobalSearchViewModel(title), vm: new MigrationViewModel(mangaId, targetId) };
    screens.set(route, screen);
  } else {
    screen.search.readySearch();
    const missed = mangaChangedSince(screen.search.seenChange);
    if (missed === "all" || missed.length > 0) void screen.search.refreshShown(missed);
  }
  const { search, vm } = screen;

  globalSearchScreenContent(host, search, {
    title: t("Migrate {title}", { title }),
    onSourceClick: (source) => {
      rememberSource(source);
      store.navigate("source", { sourceId: source.id, query: search.query.value });
    },
    onMangaClick: (manga) => vm.selectTarget(manga),
    onMangaLongClick: (manga) => store.navigate("manga", { mangaId: String(manga.id) }),
  });

  vm.onFinished = (migrated) => {
    if (store.getRoute() !== route) return;
    store.goBack(true);
    if (store.getRoute().page === "manga") store.replace("manga", { mangaId: String(migrated.id) });
  };

  let closeDialog: (() => void) | null = null;
  let shownFor: number | null = null;
  let compareHost: HTMLElement | null = null;
  const sourceNameOf = (manga: Manga | null) =>
    (manga && (manga.source?.display_name ?? search.installedSources.value.find((s) => s.id === manga.source_id)?.display_name)) || t("Unknown");
  const close = () => {
    closeDialog?.();
    closeDialog = null;
    shownFor = null;
    compareHost = null;
  };

  function drawDialog(): void {
    const target = vm.target.value;
    if (!target || !host.isConnected) return close();
    if (vm.running.value) {
      if (shownFor === -1) return;
      close();
      shownFor = -1;
      closeDialog = migrationProgressDialog().close;
      return;
    }
    const comparison = migrationComparison(sourceNameOf(vm.from.value), sourceNameOf(target), vm.fromChapters.value, vm.targetChapters.value, () =>
      store.navigate("manga", { mangaId: String(target.id) }),
    );
    if (shownFor === target.id && compareHost) {
      compareHost.replaceChildren(comparison);
      return;
    }
    close();
    shownFor = target.id;
    compareHost = el("div", {}, comparison);
    closeDialog = openDialog({
      title: t("Migrate to {title}?", { title: target.title }),
      class: "migration-dialog",
      body: [
        compareHost,
        el("p", {}, t("Migrate moves the entry and removes the old one from the library, copy keeps both.")),
        ...MIGRATION_OPTIONS.map((option) => optionRow(option.key, t(option.label), option.hint ? t(option.hint) : null)),
      ],
      confirm: { label: t("Migrate"), onClick: () => void vm.migrate(target, true) },
      neutral: { label: t("Copy"), onClick: () => void vm.migrate(target, false) },
      dismissText: t("Cancel"),
      dismissOnConfirm: false,
      onDismiss: () => {
        closeDialog = null;
        close();
        vm.selectTarget(null);
      },
    });
  }

  onMangaChanged(host, (ids) => void search.refreshShown(ids));
  whileConnected(
    host,
    () => (search.seenChange = changeSeq()),
    vm.target.subscribe(drawDialog),
    vm.running.subscribe(drawDialog),
    vm.from.subscribe(drawDialog),
    vm.fromChapters.subscribe(drawDialog),
    vm.targetChapters.subscribe(drawDialog),
    search.installedSources.subscribe(drawDialog),
    close,
  );
  drawDialog();
}
