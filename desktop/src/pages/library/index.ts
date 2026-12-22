import { noServerState } from "../../components/empty-state";
import { toolbar } from "../../components/toolbar";
import { t } from "../../i18n";
import { store } from "../../state/store";
import { whileConnected } from "../../utils/lifecycle";
import { libraryScreenContent } from "./components/library-screen-content";
import { LibraryScreenViewModel } from "./view-model";

export function renderLibraryPage(host: HTMLElement): void {
  if (!store.state.serverConfigured) {
    host.append(toolbar({ title: t("Library") }).root, noServerState());
    return;
  }
  const vm = new LibraryScreenViewModel();
  libraryScreenContent(host, vm);
  vm.start(host);
  whileConnected(host, () => vm.dispose());
}
