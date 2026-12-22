import { whileConnected } from "../../utils/lifecycle";
import { categoriesScreenContent } from "./components/categories-screen-content";
import { CategoriesScreenViewModel } from "./view-model";

export function renderCategoriesPage(host: HTMLElement): void {
  const vm = new CategoriesScreenViewModel();
  categoriesScreenContent(host, vm);
  vm.start();
  whileConnected(host, () => vm.flush());
}
