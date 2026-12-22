import { ipc } from "../../../../api/ipc";
import { t } from "../../../../i18n";
import { el } from "../../../../utils/dom";

interface Credit {
  name: string;
  license: string;
  url: string;
}

const UPSTREAMS: Credit[] = [
  { name: "Suwayomi-Bunko", license: "MPL-2.0", url: "https://github.com/Suwayomi/Suwayomi-Bunko" },
  { name: "Suwayomi-JUI", license: "MPL-2.0", url: "https://github.com/Suwayomi/Suwayomi-JUI" },
  { name: "Suwayomi-Server", license: "MPL-2.0", url: "https://github.com/Suwayomi/Suwayomi-Server" },
  { name: "Suwayomi-Tsumiru", license: "MPL-2.0", url: "https://github.com/Suwayomi/Suwayomi-Tsumiru" },
  { name: "Komikku", license: "Apache-2.0", url: "https://github.com/komikku-app/komikku" },
  { name: "Mihon", license: "Apache-2.0", url: "https://github.com/mihonapp/mihon" },
  { name: "Tachiyomi", license: "Apache-2.0", url: "https://github.com/tachiyomiorg/tachiyomi" },
];

function creditRow(credit: Credit): HTMLElement {
  return el(
    "button",
    { class: "credit-row", title: credit.url, onClick: () => void ipc.openUrl(credit.url) },
    el("span", { class: "credit-name" }, credit.name),
    el("span", { class: "credit-license" }, credit.license),
  );
}

function section(title: string, credits: Credit[]): HTMLElement {
  return el("section", { class: "credits" }, el("h2", { class: "section-title" }, title), ...credits.map(creditRow));
}

export function upstreamCredits(): HTMLElement[] {
  return [section(t("Built on"), UPSTREAMS)];
}
