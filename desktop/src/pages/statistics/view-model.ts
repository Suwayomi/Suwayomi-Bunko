import type { LibraryStatistics } from "../../api/bindings";
import { ipc } from "../../api/ipc";
import { StateFlow } from "../../utils/state-flow";

type StatisticsState = { kind: "loading" } | { kind: "failed"; error: unknown } | { kind: "loaded"; statistics: LibraryStatistics };

export class StatisticsScreenViewModel {
  readonly state = new StateFlow<StatisticsState>({ kind: "loading" });
  private generation = 0;

  constructor() {
    this.load();
  }

  load(): void {
    const generation = ++this.generation;
    this.state.value = { kind: "loading" };
    ipc.getLibraryStatistics().then(
      (statistics) => generation === this.generation && (this.state.value = { kind: "loaded", statistics }),
      (error: unknown) => generation === this.generation && (this.state.value = { kind: "failed", error }),
    );
  }

  dispose(): void {
    this.generation++;
  }
}
