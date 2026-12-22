import { t } from "../i18n";
import { navRoutes, routeById, type PageId } from "../routes";
import { withShortcut, type KeyAction } from "../state/key-bindings";
import { store } from "../state/store";
import { clear, el } from "../utils/dom";
import { icon } from "../utils/icons";

let unmount: (() => void) | null = null;

export function mountRail(host: HTMLElement): void {
  unmount?.();
  clear(host);
  host.classList.add("rail");
  host.setAttribute("aria-label", t("Navigation"));

  const items = new Map<PageId, HTMLButtonElement>();
  const list = el("div", { class: "rail-items" });
  navRoutes.forEach((route) => {
    const nav = route.nav!;
    const button = el(
      "button",
      {
        class: "rail-item",
        onClick: () => store.switchTo(route.id),
      },
      el("span", { class: "rail-pill" }, icon(nav.icon, "rail-icon-off"), icon(nav.selectedIcon, "rail-icon-on")),
      el("span", { class: "rail-label" }, t(nav.label)),
    );
    items.set(route.id, button);
    list.appendChild(button);
  });

  host.append(el("div", { class: "rail-brand", title: "Bunko" }, el("span", { class: "brand-mark" }, "文")), list);

  const titles = () => {
    for (const [id, button] of items) button.title = withShortcut(t(routeById.get(id)!.nav!.label), `nav.${id}` as KeyAction);
  };
  const refresh = () => {
    const page = store.getRoute().page;
    const root = store.rootPage();
    const lit = routeById.get(page)?.nav ? page : routeById.get(root)?.nav ? root : (routeById.get(page)?.parent ?? page);
    for (const [id, button] of items) {
      const active = id === lit;
      button.classList.toggle("active", active);
      if (active) button.setAttribute("aria-current", "page");
      else button.removeAttribute("aria-current");
    }
  };
  const stops = [store.subscribeRoute(refresh), store.select((s) => [s.settings.key_bindings] as const, titles)];
  unmount = () => stops.forEach((stop) => stop());
  titles();
  refresh();
}
