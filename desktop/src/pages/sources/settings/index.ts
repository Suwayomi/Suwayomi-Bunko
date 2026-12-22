import { toolbar } from "../../../components/toolbar";
import { t } from "../../../i18n";
import { el } from "../../../utils/dom";
import { FrameBatch } from "../../../utils/frame-batch";
import { whileConnected } from "../../../utils/lifecycle";
import { sourceSettingsScreenContent } from "./components/source-settings-screen-content";
import { SourceSettingsScreenViewModel } from "./view-model";

export function renderSourceSettingsPage(host: HTMLElement, params: Record<string, string>): void {
  const vm = new SourceSettingsScreenViewModel(params.sourceId);
  const body = el("div", { class: "settings-form" });
  const draw = sourceSettingsScreenContent(body, vm);
  host.append(
    toolbar({ title: t("Settings"), subtitle: params.name || undefined, back: true }).root,
    el("div", { class: "page-scroll" }, body),
  );
  const batch = new FrameBatch<"settings">(() => draw());
  const redraw = () => batch.mark("settings");
  draw();
  whileConnected(host, vm.loading.subscribe(redraw), vm.sourceSettings.subscribe(redraw), vm.failed.subscribe(redraw), () => batch.cancel());
}
