import { type Category, DEFAULT_CATEGORY_ID } from "../../api/bindings";
import { ipc, IpcError } from "../../api/ipc";
import { stillOnServer } from "../../state/server-scope";
import { Mutex, StateFlow } from "../../utils/state-flow";
import { errorToast } from "../../components/connection-error";

export interface MenuCategory {
  key: string;
  id: number | null;
  order: number;
  name: string;
  default: boolean;
  size: number;
}

const SYNC_DELAY_MS = 1000;

let keys = 0;


function toMenuCategory(c: Category): MenuCategory {
  return { key: `id-${c.id}`, id: c.id, order: c.order, name: c.name, default: c.default, size: c.size };
}

const byOrder = (a: { order: number }, b: { order: number }) => a.order - b.order;

export class CategoriesScreenViewModel {
  readonly categories = new StateFlow<MenuCategory[] | null>(null);
  readonly loadError = new StateFlow<{ error: unknown } | null>(null);
  private readonly sameServer = stillOnServer();
  private original: Category[] = [];
  private readonly mutex = new Mutex();
  private edits = 0;
  private synced = 0;
  private timer = 0;
  private unsure = false;
  private readonly maybeCreated = new Map<string, string>();

  start(): void {
    this.loadError.value = null;
    void this.mutex.withLock(() => this.getCategories());
  }

  private async fetch(onError: (err: unknown) => void = errorToast): Promise<Category[] | null> {
    if (!this.sameServer()) return null;
    try {
      return (await ipc.getCategories()).filter((c) => c.id !== DEFAULT_CATEGORY_ID).sort(byOrder);
    } catch (err) {
      onError(err);
      return null;
    }
  }

  private async getCategories(): Promise<void> {
    const first = this.categories.value === null;
    const categories = await this.fetch(first ? (error) => (this.loadError.value = { error }) : errorToast);
    if (categories === null) return;
    this.original = categories;
    this.categories.value = categories.map(toMenuCategory);
  }

  private edit(next: MenuCategory[]): void {
    this.categories.value = next;
    this.edits += 1;
    window.clearTimeout(this.timer);
    this.timer = window.setTimeout(() => void this.sync(), SYNC_DELAY_MS);
  }

  private get list(): MenuCategory[] {
    return this.categories.value ?? [];
  }

  private keyNow(category: MenuCategory): string | null {
    const list = this.list;
    const found =
      list.find((c) => c.key === category.key) ??
      (category.id !== null ? list.find((c) => c.id === category.id) : list.find((c) => c.name === category.name));
    return found?.key ?? null;
  }

  renameCategory(category: MenuCategory, newName: string): void {
    const key = this.keyNow(category);
    if (key === null) return;
    this.edit(this.list.map((c) => (c.key === key ? { ...c, name: newName } : c)).sort(byOrder));
  }

  deleteCategory(category: MenuCategory): void {
    const key = this.keyNow(category);
    if (key === null) return;
    this.edit(this.list.filter((c) => c.key !== key));
  }

  createCategory(name: string): void {
    this.edit([...this.list, { key: `new-${++keys}`, id: null, order: this.list.length + 1, name, default: false, size: 0 }]);
  }

  moveUp(category: MenuCategory): void {
    this.move(category, -1);
  }

  moveDown(category: MenuCategory): void {
    this.move(category, 1);
  }

  private move(category: MenuCategory, by: number): void {
    const list = [...this.list];
    const index = list.findIndex((c) => c.key === category.key);
    const to = index + by;
    if (index === -1 || to < 0 || to >= list.length) return;
    list.splice(to, 0, ...list.splice(index, 1));
    this.edit(list.map((c, i) => ({ ...c, order: i + 1 })));
  }

  flush(): void {
    if (this.edits === this.synced) return;
    window.clearTimeout(this.timer);
    void this.sync();
  }

  private sync(): Promise<void> {
    return this.mutex.withLock(async () => {
      const edits = this.edits;
      if (edits === this.synced) return;
      if (this.unsure && !(await this.catchUp())) return;
      const changed = await this.updateRemoteCategories(this.list);
      if (changed === null) return;
      this.synced = edits;
      this.original = changed;
      if (this.edits === edits) {
        this.categories.value = changed.map(toMenuCategory);
        return;
      }
      this.categories.value = this.list.map((c) => {
        if (c.id !== null) return c;
        const created = changed.find((u) => u.name === c.name);
        return created ? { ...c, id: created.id } : c;
      });
    });
  }

  private async catchUp(): Promise<boolean> {
    const now = await this.fetch();
    if (now === null) return false;
    const known = new Set(this.original.map((c) => c.id));
    this.original = this.original.flatMap((c) => now.find((u) => u.id === c.id) ?? []);
    for (const [key, name] of this.maybeCreated) {
      const created = now.find((u) => u.name === name && !known.has(u.id));
      if (created) this.keepCreated(key, created);
    }
    this.maybeCreated.clear();
    this.unsure = false;
    return true;
  }

  private keepCreated(key: string, created: Category): void {
    this.original = [...this.original, created];
    this.categories.value = this.list.map((c) => (c.key === key ? { ...c, id: created.id } : c));
  }

  private async updateRemoteCategories(categories: MenuCategory[]): Promise<Category[] | null> {
    let lost = false;
    const send = async <T>(call: () => Promise<T>, arrived: (answer: T) => void, unanswered: () => void = () => undefined): Promise<void> => {
      if (!this.sameServer()) return;
      try {
        arrived(await call());
      } catch (err) {
        if (err instanceof IpcError && err.connection !== null) {
          lost = this.unsure = true;
          unanswered();
        }
        errorToast(err);
      }
    };
    const known = this.original;
    for (const c of categories.filter((each) => each.id === null)) {
      await send(() => ipc.createCategory(c.name), (created) => this.keepCreated(c.key, created), () => this.maybeCreated.set(c.key, c.name));
    }
    for (const { id, name } of known) {
      const category = categories.find((c) => c.id === id);
      if (!category) {
        await send(() => ipc.deleteCategory(id), () => (this.original = this.original.filter((c) => c.id !== id)));
      } else if (category.name !== name) {
        const renamed = category.name;
        await send(() => ipc.modifyCategory(id, renamed), () => (this.original = this.original.map((c) => (c.id === id ? { ...c, name: renamed } : c))));
      }
    }
    let updated = await this.fetch();
    for (const category of [...categories].sort(byOrder)) {
      const current = updated?.find((u) => u.id === category.id || u.name === category.name);
      if (!current || current.order === category.order) continue;
      let moved: Category[] | null = null;
      await send(() => ipc.reorderCategory(current.id, category.order), (next) => (moved = next));
      updated = moved ?? (await this.fetch());
    }
    return lost || !this.sameServer() ? null : updated;
  }
}
