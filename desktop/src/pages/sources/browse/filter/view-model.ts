import type { SourceFilter } from "../../../../api/bindings";
import { ipc } from "../../../../api/ipc";
import { keepEqual } from "../../../../utils/same";
import { StateFlow } from "../../../../utils/state-flow";
import { errorToast } from "../../../../components/connection-error";

export class SourceFiltersViewModel {
  readonly loading = new StateFlow(true);
  readonly filters = new StateFlow<SourceFilter[]>([]);
  readonly showingFilters = new StateFlow(false);
  private request = 0;
  private loaded: SourceFilter[] = [];

  private readonly sourceId: string;
  constructor(sourceId: string) {
    this.sourceId = sourceId;
    this.getFilters();
  }

  get filterButtonEnabled(): boolean {
    return this.filters.value.length > 0;
  }

  setShowingFilters(show: boolean): void {
    this.showingFilters.value = show;
  }

  private getFilters(): void {
    const request = ++this.request;
    this.loading.value = true;
    ipc.getFilterList(this.sourceId).then(
      (filters) => {
        if (request !== this.request) return;
        if (keepEqual(this.loaded, filters) !== this.loaded) this.show(filters);
        this.loading.value = false;
      },
      (error) => {
        if (request !== this.request) return;
        errorToast(error);
        this.loading.value = false;
      },
    );
  }

  private show(filters: SourceFilter[]): void {
    this.loaded = filters;
    this.filters.value = structuredClone(filters);
  }

  resetFilters(): void {
    this.show(this.loaded);
    this.getFilters();
  }
}
