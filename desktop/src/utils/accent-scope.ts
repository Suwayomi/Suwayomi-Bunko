import type { CoverAccentScheme } from "../api/bindings";

export const ACCENT_VARS: ReadonlyArray<readonly [keyof CoverAccentScheme, string]> = [
  ["primary", "--accent"],
  ["on_primary", "--on-accent"],
  ["primary_container", "--accent-container"],
  ["on_primary_container", "--on-accent-container"],
  ["surface_1", "--surface-1"],
  ["surface_2", "--surface-2"],
  ["surface_3", "--surface-3"],
];

let provider: HTMLElement | null = null;

export function provideOverlayAccent(scope: HTMLElement): () => void {
  provider = scope;
  return () => {
    if (provider === scope) provider = null;
  };
}

export function inheritOverlayAccent(root: HTMLElement): () => void {
  const scope = provider?.isConnected ? provider : null;
  if (!scope) return () => undefined;
  root.classList.add("accent-scope");
  const copy = () => {
    for (const [, name] of ACCENT_VARS) {
      const value = scope.style.getPropertyValue(name);
      if (value) root.style.setProperty(name, value);
      else root.style.removeProperty(name);
    }
  };
  copy();
  if ("accentReady" in scope.dataset) root.dataset.accentReady = "";
  const watch = new MutationObserver(copy);
  watch.observe(scope, { attributes: true, attributeFilter: ["style"] });
  return () => watch.disconnect();
}
