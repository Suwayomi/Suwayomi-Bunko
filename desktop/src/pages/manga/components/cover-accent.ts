import type { Manga, MangaCover } from "../../../api/bindings";
import { events, ipc, on } from "../../../api/ipc";
import { provideOverlayAccent, ACCENT_VARS } from "../../../utils/accent-scope";
import { whileConnected } from "../../../utils/lifecycle";
import { themeChoice } from "../../../utils/theme";
import { store } from "../../../state/store";

export function mangaCover(manga: Manga): MangaCover {
  return { id: manga.id, thumbnail_url: manga.thumbnail_url, thumbnail_url_last_fetched: manga.thumbnail_url_last_fetched };
}

export function coverAccentTheme(scope: HTMLElement, mangaId: number): (manga: Manga) => void {
  scope.classList.add("accent-scope");
  let asked = 0;
  const apply = async () => {
    const ask = ++asked;
    const { preset, dark, pureBlack } = themeChoice(store.state.settings);
    const scheme = await ipc.getCoverAccent(mangaId, preset, dark, pureBlack).catch(() => null);
    if (ask !== asked) return;
    for (const [key, name] of ACCENT_VARS) {
      if (scheme) scope.style.setProperty(name, scheme[key]);
      else scope.style.removeProperty(name);
    }
    if (!("accentReady" in scope.dataset)) {
      getComputedStyle(scope).getPropertyValue("--accent");
      scope.dataset.accentReady = "";
    }
  };
  void apply();
  const themes = new MutationObserver(() => void apply());
  themes.observe(document.documentElement, { attributes: true, attributeFilter: ["data-theme", "data-black"] });
  whileConnected(
    scope,
    () => themes.disconnect(),
    provideOverlayAccent(scope),
    on(events.coverAccentsChanged, ({ ids }) => {
      if (ids.includes(mangaId)) void apply();
    }),
  );
  return (manga) => void ipc.recordCoverAccent(mangaCover(manga)).catch(() => undefined);
}
