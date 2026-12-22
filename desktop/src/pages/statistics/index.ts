import { matchesKey } from "../../state/key-bindings";
import { onWindow, whileConnected } from "../../utils/lifecycle";
import { statisticsScreenContent } from "./components/statistics-screen-content";
import { StatisticsScreenViewModel } from "./view-model";

export function renderStatisticsPage(host: HTMLElement): void {
  const vm = new StatisticsScreenViewModel();
  statisticsScreenContent(host, vm);
  const onKey = (ev: KeyboardEvent) => {
    if (!matchesKey(ev, "refresh")) return;
    ev.preventDefault();
    vm.load();
  };
  whileConnected(host, onWindow("keydown", onKey), () => vm.dispose());
}
