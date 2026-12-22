import type { ImageSaveTarget, NavigationMode, ReaderModeSettings, TappingInvertMode } from "../../../api/bindings";
import { ipc } from "../../../api/ipc";
import { openDialog } from "../../../components/dialog";
import { t } from "../../../i18n";
import { overlayOpen } from "../../../components/overlay";
import { isTyping, keyActionOf, type KeyAction } from "../../../state/key-bindings";
import { store } from "../../../state/store";
import { el, reflow } from "../../../utils/dom";
import { motionMs } from "../../../utils/motion";
import { sameValues } from "../../../utils/same";
import type { Navigation } from "../model/navigation";
import type { ReaderPage } from "../model/reader-page";
import { ViewerNavigation } from "../navigation/viewer-navigation";
import { toReaderFailure } from "../reader-failure";
import type { ReaderMenuViewModel } from "../view-model";
import { continuousReader } from "../viewer/continuous";
import { pagerReader } from "../viewer/pager";
import { failureView, type Mounted } from "./reader-image";
import { readerBottomBar, readerPageNumber, readerTopBar, type HudBar } from "./reader-hud";
import { onWindow } from "../../../utils/lifecycle";

const PAGE_KEYS: ReadonlyArray<[KeyAction, Navigation]> = [
  ["reader.next", "NEXT"],
  ["reader.previous", "PREV"],
  ["reader.up", "UP"],
  ["reader.down", "DOWN"],
  ["reader.left", "LEFT"],
  ["reader.right", "RIGHT"],
];

function readerLayout(vm: ReaderMenuViewModel, mode: ReaderModeSettings, onLongPress: () => void): Mounted {
  let built: { mode: NavigationMode; invert: TappingInvertMode; navigation: ViewerNavigation | null } | null = null;
  const navigationFor = (navigationMode: NavigationMode, invert: TappingInvertMode) => {
    if (built?.mode !== navigationMode || built.invert !== invert) built = { mode: navigationMode, invert, navigation: ViewerNavigation.of(navigationMode, invert) };
    return built.navigation;
  };
  const onTap = (x: number, y: number, width: number, height: number) => {
    if (vm.autoScroll.value && !vm.readerSettingsMenuOpen.value) vm.setAutoScroll(false);
    const navigationMode = vm.readerModeSettings.value?.navigation_mode ?? mode.navigation_mode;
    const navigation = navigationFor(navigationMode, store.state.settings.reader_tapping_invert_mode);
    vm.navigate(navigation?.getAction(x, y, width, height) ?? "MENU");
  };
  const opts = { direction: mode.direction, onTap, onLongPress };
  return mode.continuous
    ? continuousReader(vm, { ...opts, maxSize: mode.max_size, padding: mode.padding, fitSize: mode.fit_size })
    : pagerReader(vm, mode.image_scale, opts);
}

function openSaveDialog(vm: ReaderMenuViewModel, page: ReaderPage): void {
  const target = vm.imageSaveTarget;
  let dontAsk = false;
  const save = (picked: ImageSaveTarget) => {
    close();
    vm.savePage(page, picked, dontAsk);
  };
  const option = (label: string, picked: ImageSaveTarget) => el("button", { class: "sheet-row", onClick: () => save(picked) }, label);
  const body =
    target === "Ask"
      ? [
          option(t("Save to this computer"), "Phone"),
          option(t("Save to server"), "Server"),
          el(
            "label",
            { class: "check-row" },
            el("input", { type: "checkbox", onChange: (ev: Event) => (dontAsk = (ev.target as HTMLInputElement).checked) }),
            t("Don't ask again"),
          ),
        ]
      : [option(t("Save image"), target)];
  const close = openDialog({ title: t("Page {n}", { n: page.index2 + 1 }), body, dismissText: t("Cancel") });
}

export function readerMenu(host: HTMLElement, vm: ReaderMenuViewModel, onCloseRequest: () => void): () => void {
  const root = el("div", { class: "reader", tabindex: "0" });
  const viewport = el("div", { class: "reader-viewport" });
  const dimmer = el("div", { class: "reader-dimmer" });
  const hud = el("div", { class: "reader-hud" });
  const status = el("div", { class: "reader-status" });
  const pageNumber = readerPageNumber(vm);
  root.append(viewport, dimmer, pageNumber.element, hud, status);
  host.append(root);

  let viewer: Mounted | null = null;
  let viewerFor: { session: number; mode: ReaderModeSettings } | null = null;
  const onLongPress = () => {
    const page = vm.currentPage.value;
    if (page?.kind === "page") openSaveDialog(vm, page);
  };

  const drawViewer = () => {
    const state = vm.state.value;
    const mode = vm.readerModeSettings.value;
    const chapter = vm.chapter;
    const ready = state.kind === "Loaded" && chapter !== null && mode !== null;
    if (!ready) {
      viewer?.dispose();
      viewer = null;
      viewerFor = null;
      viewport.replaceChildren();
      status.hidden = false;
      const error = state.kind === "Error" ? state.error : null;
      status.replaceChildren(
        error
          ? el(
              "div",
              { class: "reader-error" },
              ...failureView(toReaderFailure(error, vm.sourceMissing)),
              el("button", { class: "btn btn-tonal", onClick: () => vm.reload() }, t("Retry")),
            )
          : el("div", { class: "ring waiting", role: "progressbar", "aria-label": t("Loading") }),
      );
      return;
    }
    if (!vm.pages.value.some((p) => p.kind === "page")) {
      const loading = chapter.pages.value.kind === "Loading";
      status.hidden = false;
      status.replaceChildren(loading ? el("div", { class: "ring waiting", role: "progressbar", "aria-label": t("Loading") }) : el("div", { class: "reader-error" }, el("p", {}, t("No pages found"))));
      return;
    }
    status.hidden = true;
    const session = vm.readerSession.value;
    if (viewerFor?.session === session && sameValues(viewerFor.mode, mode, ["navigation_mode"])) return;
    viewerFor = { session, mode };
    viewer?.dispose();
    viewer = readerLayout(vm, mode, onLongPress);
    viewport.replaceChildren(viewer.element);
  };

  let bars: { top: HudBar; bottom: HudBar } | null = null;
  let barsExit = 0;
  const drawHud = () => {
    const open = vm.readerSettingsMenuOpen.value && vm.readerModeSettings.value !== null && vm.chapter !== null;
    root.classList.toggle("menu-open", open);
    pageNumber.update();
    if (open) {
      window.clearTimeout(barsExit);
      barsExit = 0;
      if (bars) {
        bars.top.update();
        bars.bottom.update();
      } else {
        bars = { top: readerTopBar(vm, onCloseRequest), bottom: readerBottomBar(vm) };
        hud.replaceChildren(bars.top.element, bars.bottom.element);
        reflow(hud);
      }
      hud.classList.add("shown");
    } else if (bars && !barsExit) {
      hud.classList.remove("shown");
      if (hud.contains(document.activeElement)) root.focus();
      barsExit = window.setTimeout(() => {
        barsExit = 0;
        bars = null;
        hud.replaceChildren();
      }, motionMs("--dur-med"));
    }
  };

  const drawLook = () => {
    const settings = store.state.settings;
    root.dataset.background = settings.reader_background;
    dimmer.style.opacity = String(settings.reader_dimmer ?? 0);
  };

  let hudFrame = 0;
  const scheduleHud = () => {
    if (!hudFrame) hudFrame = requestAnimationFrame(() => ((hudFrame = 0), drawHud()));
  };

  const stops = [
    vm.state.subscribe(drawViewer),
    vm.readerModeSettings.subscribe(() => (drawViewer(), scheduleHud())),
    vm.readerSession.subscribe(drawViewer),
    vm.pages.subscribe(() => (drawViewer(), scheduleHud())),
    vm.viewerChapters.subscribe(scheduleHud),
    vm.readerSettingsMenuOpen.subscribe(scheduleHud),
    vm.currentPage.subscribe(scheduleHud),
    vm.autoScroll.subscribe(scheduleHud),
    vm.manga.subscribe(scheduleHud),
    store.select((s) => [s.settings.reader_background, s.settings.reader_dimmer] as const, drawLook),
    store.select((s) => [s.settings.incognito, s.settings.reader_show_page_number] as const, scheduleHud),
  ];
  drawLook();
  drawViewer();
  drawHud();

  const keyHandlers = new Map<KeyAction, () => void>([
    ["reader.fullscreen", () => void ipc.toggleFullscreen()],
    ["reader.menu", () => vm.navigate("MENU")],
    ["reader.previousChapter", () => vm.movePrevChapter()],
    ["reader.nextChapter", () => vm.moveNextChapter()],
    ...PAGE_KEYS.map(([action, region]): [KeyAction, () => void] => [action, () => vm.navigate(region)]),
  ]);
  const keyActions = [...keyHandlers.keys()];
  const onKey = (ev: KeyboardEvent) => {
    if (ev.defaultPrevented || overlayOpen() || isTyping(ev.target)) return;
    if (ev.target instanceof Element && ev.target.closest('[role="menu"]')) return;
    const target = ev.target as HTMLInputElement | null;
    if (target?.tagName === "INPUT" && target.type === "range" && ev.key.startsWith("Arrow")) return;
    if ((ev.key === "Enter" || ev.key === " ") && ev.target instanceof Element && ev.target.matches("button:focus-visible, a[href]:focus-visible")) return;
    if (ev.key === "Escape" && !ev.ctrlKey && !ev.altKey && !ev.shiftKey && vm.readerSettingsMenuOpen.value) {
      ev.preventDefault();
      vm.setReaderSettingsMenuOpen(false);
      return;
    }
    const action = keyActionOf(ev, keyActions);
    if (!action) return;
    ev.preventDefault();
    keyHandlers.get(action)!();
  };
  const stopKeys = onWindow("keydown", onKey, true);
  root.focus();

  return () => {
    stopKeys();
    if (hudFrame) cancelAnimationFrame(hudFrame);
    window.clearTimeout(barsExit);
    for (const stop of stops) stop();
    viewer?.dispose();
  };
}
