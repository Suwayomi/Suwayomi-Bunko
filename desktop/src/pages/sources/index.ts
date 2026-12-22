import { open } from "@tauri-apps/plugin-dialog";
import { noServerState } from "../../components/empty-state";
import { toolbar } from "../../components/toolbar";
import { t } from "../../i18n";
import { matchesKey } from "../../state/key-bindings";
import { combineSources } from "../../state/server-listeners";
import { store } from "../../state/store";
import { el } from "../../utils/dom";
import { onWindow, whileConnected } from "../../utils/lifecycle";
import { extensionsScreenContent, openLanguageDialog } from "../extensions/components/extensions-screen-content";
import { extensionItems, extensionLanguages, ExtensionsScreenViewModel } from "../extensions/view-model";
import { migrationSourcesContent } from "../migration/components/migration-sources-content";
import { MigrationLibraryViewModel } from "../migration/migration-library-view-model";
import { sourceHomeScreenContent } from "./home/components/source-home-screen-content";
import { SourceHomeScreenViewModel } from "./home/view-model";
import { drawTabRow } from "../../components/tabs";
import { enabledLanguages, rememberSource } from "../../state/sources";

const SOURCES = 0;
const EXTENSIONS = 1;
const MIGRATE = 2;

let lastTab = SOURCES;
let sourcesQuery = "";

export function renderBrowsePage(host: HTMLElement, params: Record<string, string> = {}): void {
  if (!store.state.serverConfigured) {
    host.append(
      toolbar({ title: t("Browse") }).root,
      noServerState(),
    );
    return;
  }
  let tab = params.tab === "extensions" ? EXTENSIONS : params.tab === "migrate" ? MIGRATE : params.tab === "sources" ? SOURCES : lastTab;

  const sourcesVm = new SourceHomeScreenViewModel();
  let extensionsVm: ExtensionsScreenViewModel | null = null;
  let migrationVm: MigrationLibraryViewModel | null = null;

  const barSlot = el("div", { class: "browse-toolbar" });
  const tabBar = el("div", { class: "tabs", role: "tablist" });
  const sourcesBody = el("div", { class: "history-body source-home-body", role: "tabpanel" });
  const extensionsBody = el("div", { class: "history-body source-home-body", role: "tabpanel" });
  const migrateBody = el("div", { class: "history-body source-home-body", role: "tabpanel" });
  host.append(el("div", { class: "browse-screen" }, barSlot, tabBar, sourcesBody, extensionsBody, migrateBody));
  const drawMigration = migrationSourcesContent(migrateBody, {
    onSourceClick: (item) => store.navigate("migration-manga", item.source ? { sourceId: item.sourceId, name: item.source.display_name } : { sourceId: item.sourceId }),
    onRetry: () => void migrationVm?.load(),
  });

  const drawSources = sourceHomeScreenContent(sourcesBody, {
    onSourceClick: (source) => {
      rememberSource(source);
      store.navigate("source", { sourceId: source.id });
    },
    onLatestClick: (source) => {
      rememberSource(source);
      store.navigate("source", { sourceId: source.id, latest: "1" });
    },
    onTogglePinned: (source) => sourcesVm.togglePinned(source),
    onRetry: () => sourcesVm.load(),
  });

  const drawExtensions = extensionsScreenContent(extensionsBody, {
    installExtension: (e) => extensionsVm?.install(e),
    updateExtension: (e) => extensionsVm?.update(e),
    uninstallExtension: (e) => extensionsVm?.uninstall(e),
    onRetry: () => {
      extensionsVm?.state.update((s) => ({ ...s, error: null }));
      void extensionsVm?.getExtensions();
    },
  });
  const redrawExtensions = () => {
    if (!extensionsVm) return;
    const s = extensionsVm.state.value;
    if (s.extensionList == null) {
      drawExtensions(s.error != null ? { kind: "failed", error: s.error } : { kind: "loading" });
      return;
    }
    drawExtensions({ kind: "loaded", items: extensionItems(s.extensionList, extensionLanguages(), s.searchQuery, s.workingExtensions) });
  };

  let openSearch = () => {};

  const installFromFile = async () => {
    const picked = await open({
      title: t("Install extension"),
      filters: [{ name: t("Extensions"), extensions: ["apk", "jar"] }],
    }).catch(() => null);
    if (typeof picked === "string" && picked) await extensionsVm?.installFile(picked);
  };

  function drawToolbar(): void {
    openSearch = () => {};
    if (tab === SOURCES) {
      const bar = toolbar({
        title: t("Browse"),
        search: {
          placeholder: t("Search every source"),
          value: sourcesQuery,
          onInput: (value) => (sourcesQuery = value),
          onSubmit: (value) => value.trim() !== "" && store.navigate("global-search", { query: value }),
        },
        actions: [
          { icon: "search", label: t("Search every source"), shortcut: "search", onClick: () => openSearch() },
          {
            icon: "translate",
            label: t("Languages"),
            onClick: () => openLanguageDialog(enabledLanguages(), sourcesVm.sourceLanguages(), (langs) => sourcesVm.setEnabledLanguages(langs)),
          },
          { icon: "refresh", label: t("Refresh"), shortcut: "refresh", onClick: () => sourcesVm.load() },
        ],
      });
      openSearch = () => bar.search?.open();
      barSlot.replaceChildren(bar.root);
      return;
    }
    if (tab === MIGRATE) {
      barSlot.replaceChildren(
        toolbar({ title: t("Browse"), actions: [{ icon: "refresh", label: t("Refresh"), shortcut: "refresh", onClick: () => void migrationVm?.load() }] }).root,
      );
      return;
    }
    const vm = extensionsVm!;
    const bar = toolbar({
      title: t("Browse"),
      search: { placeholder: t("Search extensions"), value: vm.state.value.searchQuery, onInput: (value) => vm.setQuery(value) },
      actions: [
        { icon: "search", label: t("Search"), shortcut: "search", onClick: () => openSearch() },
        {
          icon: "translate",
          label: t("Languages"),
          onClick: () => openLanguageDialog(extensionLanguages(), vm.availableLangs(), (langs) => vm.setEnabledLanguages(langs)),
        },
        { icon: "add", label: t("Install from file"), onClick: () => void installFromFile() },
        { icon: "refresh", label: t("Refresh"), shortcut: "refresh", onClick: () => void vm.getExtensions() },
      ],
    });
    openSearch = () => bar.search?.open();
    barSlot.replaceChildren(bar.root);
  }

  const scrollTops = [0, 0, 0];
  function selectTab(next: number): void {
    const bodies = [sourcesBody, extensionsBody, migrateBody];
    if (next !== tab) scrollTops[tab] = bodies[tab].scrollTop;
    tab = next;
    lastTab = next;
    if (tab === EXTENSIONS && !extensionsVm) {
      extensionsVm = new ExtensionsScreenViewModel();
      whileConnected(host, extensionsVm.state.subscribe(redrawExtensions));
      redrawExtensions();
      void extensionsVm.getExtensions();
    }
    if (tab === MIGRATE && !migrationVm) {
      const vm = new MigrationLibraryViewModel();
      migrationVm = vm;
      whileConnected(host, vm.state.collect(drawMigration), () => vm.dispose());
      vm.start(host);
    }
    sourcesBody.hidden = tab !== SOURCES;
    extensionsBody.hidden = tab !== EXTENSIONS;
    migrateBody.hidden = tab !== MIGRATE;
    bodies[tab].scrollTop = scrollTops[tab];
    drawTabRow(tabBar, [t("Sources"), t("Extensions"), t("Migrate")], tab, selectTab);
    drawToolbar();
  }

  const onKey = (ev: KeyboardEvent) => {
    if (matchesKey(ev, "refresh")) {
      ev.preventDefault();
      if (tab === SOURCES) sourcesVm.load();
      else if (tab === EXTENSIONS) void extensionsVm?.getExtensions();
      else void migrationVm?.load();
    } else if (matchesKey(ev, "search")) {
      ev.preventDefault();
      openSearch();
    } else if (matchesKey(ev, "nextTab") || matchesKey(ev, "previousTab")) {
      ev.preventDefault();
      const back = matchesKey(ev, "previousTab");
      selectTab((tab + (back ? 2 : 1)) % 3);
    }
  };
  const stopKeys = onWindow("keydown", onKey);
  whileConnected(
    host,
    sourcesVm.state.collect(drawSources),
    store.select(
      (s) => [s.settings.enabled_langs, s.settings.pinned_sources] as const,
      () => {
        drawSources(sourcesVm.state.value);
        redrawExtensions();
      },
    ),
    stopKeys,
  );
  combineSources(host, () => sourcesVm.load());
  selectTab(tab);
  sourcesVm.load();
}
