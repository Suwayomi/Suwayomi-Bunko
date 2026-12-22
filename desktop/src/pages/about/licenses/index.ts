import { emptyState } from "../../../components/empty-state";
import { toolbar } from "../../../components/toolbar";
import { t } from "../../../i18n";
import { el } from "../../../utils/dom";
import { licensesContent, type Library } from "./components/licenses-content";
import { upstreamCredits } from "./components/upstream-credits";

export async function renderLicensesPage(host: HTMLElement): Promise<void> {
  const credits = upstreamCredits();
  const scroll = el("div", { class: "page-scroll" });
  host.append(toolbar({ title: t("Open source licenses"), back: true }).root, scroll);
  const load = async (): Promise<void> => {
    scroll.replaceChildren(licensesContent(null, credits));
    try {
      const libraries = (await import("../../../assets/licenses.json")).default as Library[];
      scroll.replaceChildren(licensesContent(libraries, credits));
    } catch {
      scroll.replaceChildren(
        el("div", { class: "licenses" }, ...credits, emptyState({ error: true, message: t("Couldn't load the list of licenses"), action: { label: t("Retry"), onClick: () => void load() } })),
      );
    }
  };
  await load();
}
