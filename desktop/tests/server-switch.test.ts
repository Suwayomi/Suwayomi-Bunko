import assert from "node:assert/strict";
import { beforeEach, describe, it } from "node:test";
import type { Category, Chapter, Extension, Manga } from "../src/api/bindings";
import { pushOverlay } from "../src/components/overlay";
import { ExtensionsScreenViewModel } from "../src/pages/extensions/view-model";
import { libraryBatchActions } from "../src/pages/library/library-batch-actions";
import { libraryResume } from "../src/pages/library/library-resume";
import { LibraryScreenViewModel } from "../src/pages/library/view-model";
import { MangaScreenViewModel } from "../src/pages/manga/view-model";
import { cachedMangaFor, MigrationLibraryViewModel } from "../src/pages/migration/migration-library-view-model";
import { MigrationListViewModel } from "../src/pages/migration/migration-list-view-model";
import { MigrationViewModel } from "../src/pages/migration/migration-view-model";
import { store } from "../src/state/store";
import { category, extension, manga } from "./fixtures";
import { answer, connectTo, settled } from "./server";
import { toasts } from "./toasts";

const never = <T>() => new Promise<T>(() => undefined);
const refused = async () => {
  throw new Error("unreachable");
};

function later<T>(): { answer: Promise<T>; arrive: (value: T) => void } {
  let arrive!: (value: T) => void;
  const answer = new Promise<T>((resolve) => (arrive = resolve));
  return { answer, arrive };
}

let servers = 0;
const nextServer = () => connectTo(`http://server-${++servers}.test`);

describe("after switching servers", () => {
  beforeEach(() => {
    nextServer();
    answer({ precacheCoverAccents: async () => undefined });
  });

  describe("the library", () => {
    const titles = (vm: LibraryScreenViewModel) => vm.mangaOf(1)?.map((m) => m.title);

    beforeEach(() => answer({ getCategories: async () => [category(1, "Reading", 1)], getCategoryManga: async () => [manga(7, "Berserk")] }));

    it("is kept on the same server and starts over on another", async () => {
      await new LibraryScreenViewModel().loadAll(false);
      const again = new LibraryScreenViewModel();
      assert.equal(again.load.kind, "loaded");
      assert.deepEqual(titles(again), ["Berserk"]);

      nextServer();
      const other = new LibraryScreenViewModel();
      assert.equal(other.load.kind, "loading");
      assert.deepEqual(other.categories, []);
      assert.equal(titles(other), undefined);
    });

    it("fails when the new server can't be reached", async () => {
      await new LibraryScreenViewModel().loadAll(false);
      nextServer();
      answer({ getCategories: refused });
      const other = new LibraryScreenViewModel();
      await other.loadAll(false);
      assert.equal(other.load.kind, "failed");
    });

    it("reports a category the new server can't list", async () => {
      await new LibraryScreenViewModel().loadAll(false);
      nextServer();
      answer({ getCategories: async () => [category(5, "New", 1), category(1, "Reading", 2)], getCategoryManga: async (id) => (id === 1 ? refused() : []) });
      const other = new LibraryScreenViewModel();
      await other.loadAll(false);
      assert.equal(titles(other), undefined);
      assert.ok(other.tabError(1));
    });

    it("never takes a late answer of the old server", async () => {
      const slow = later<Manga[]>();
      answer({ getCategoryManga: () => slow.answer });
      const loading = new LibraryScreenViewModel().loadAll(false);
      await settled();
      nextServer();
      const other = new LibraryScreenViewModel();
      slow.arrive([manga(7, "Berserk")]);
      await loading;
      assert.equal(titles(other), undefined);
      assert.equal(titles(new LibraryScreenViewModel()), undefined);
    });

    it("never takes a late list of categories of the old server", async () => {
      const slow = later<Category[]>();
      answer({ getCategories: () => slow.answer });
      const loading = new LibraryScreenViewModel().loadAll(false);
      nextServer();
      const other = new LibraryScreenViewModel();
      slow.arrive([category(1, "Reading", 1)]);
      await loading;
      assert.deepEqual(other.shownCategories(), []);
      assert.equal(new LibraryScreenViewModel().load.kind, "loading");
    });

    it("no longer offers the old server's chapter to continue", async () => {
      const chapter = { id: 70, index: 1, read: false, last_page_read: 3 } as Partial<Chapter> as Chapter;
      answer({ getLastReadChapter: async () => ({ manga: manga(7, "Berserk"), chapter }), getReaderChapters: async () => [chapter] });
      await libraryResume.refresh();
      assert.equal(libraryResume.latest?.manga.title, "Berserk");
      answer({ getLastReadChapter: () => never() });
      void libraryResume.refresh();
      assert.equal(libraryResume.latest?.manga.title, "Berserk");
      nextServer();
      void libraryResume.refresh();
      assert.equal(libraryResume.latest, null);
    });
  });

  describe("going back", () => {
    const backThrough = () => {
      const pages = [];
      while (store.goBack()) pages.push(store.getRoute().page);
      return pages;
    };

    beforeEach(() => {
      store.switchTo("browse", { tab: "sources" });
      store.navigate("migration-manga");
      store.navigate("migration-list", { mangaIds: "7", sourceIds: "1" });
      store.navigate("manga", { mangaId: "7" });
      store.navigate("settings-server");
    });

    it("skips the screens that hold the old server's titles", () => {
      store.receiveSettings({ ...store.state.settings, server_url: "http://moved.test" });
      assert.deepEqual(backThrough(), ["migration-manga", "browse"]);
      assert.deepEqual(store.getRoute().params, { tab: "sources" });
    });

    it("leaves a screen of the old server that was opened while the new address was being saved", () => {
      const rendered: string[] = [];
      const stop = store.subscribeRoute((route) => rendered.push(route.page));
      store.goBack();
      rendered.length = 0;
      store.receiveSettings({ ...store.state.settings, server_url: "http://meanwhile.test" });
      assert.deepEqual(rendered, ["migration-manga"]);

      store.switchTo("library");
      rendered.length = 0;
      store.receiveSettings({ ...store.state.settings, server_port: 4568 });
      assert.deepEqual(rendered, ["library"]);

      store.navigate("settings-server");
      rendered.length = 0;
      store.receiveSettings({ ...store.state.settings, server_port: 4569 });
      assert.deepEqual(rendered, []);
      stop();
    });

    it("still leads everywhere when the server stays the same", () => {
      store.receiveSettings({ ...store.state.settings, auth: "UI", server_fallback_url: "http://vpn.test" });
      assert.deepEqual(backThrough(), ["manga", "migration-list", "migration-manga", "browse"]);
    });
  });

  describe("the extensions", () => {
    it("are kept on the same server and load again on another", async () => {
      answer({ getExtensionList: async () => [extension("Comick", "all")] });
      await new ExtensionsScreenViewModel().getExtensions();
      assert.equal(new ExtensionsScreenViewModel().state.value.extensionList?.length, 1);
      nextServer();
      assert.ok(new ExtensionsScreenViewModel().isLoading);
    });

    it("never come from a late answer of the old server", async () => {
      const slow = later<Extension[]>();
      answer({ getExtensionList: () => slow.answer });
      const loading = new ExtensionsScreenViewModel().getExtensions();
      nextServer();
      slow.arrive([extension("Comick", "all")]);
      await loading;
      assert.ok(new ExtensionsScreenViewModel().isLoading);
    });
  });

  describe("the titles to migrate", () => {
    const berserk = () => ({ ...manga(7, "Berserk"), source_id: "1" });

    beforeEach(() => answer({ getSourceList: async () => [] }));

    it("are kept on the same server and load again on another", async () => {
      answer({ getLibraryManga: async () => [berserk()] });
      await new MigrationLibraryViewModel().load();
      assert.equal(new MigrationLibraryViewModel().state.value.kind, "loaded");
      assert.deepEqual(cachedMangaFor("1")?.map((m) => m.title), ["Berserk"]);
      nextServer();
      assert.equal(cachedMangaFor("1"), null);
      assert.equal(new MigrationLibraryViewModel().state.value.kind, "loading");
    });

    it("never come from a late answer of the old server", async () => {
      const slow = later<Manga[]>();
      answer({ getLibraryManga: () => slow.answer });
      const loading = new MigrationLibraryViewModel().load();
      nextServer();
      slow.arrive([berserk()]);
      await loading;
      assert.equal(cachedMangaFor("1"), null);
      assert.equal(new MigrationLibraryViewModel().state.value.kind, "loading");
    });
  });

  describe("what was begun on the old one", () => {
    const chapter = (id: number, downloaded: boolean) => ({ id, manga_id: 7, read: false, downloaded }) as Partial<Chapter> as Chapter;
    let sent: string[];
    const send = (command: string) => async () => {
      sent.push(command);
      return null;
    };

    beforeEach(() => {
      sent = [];
      toasts.length = 0;
    });

    describe("in the library", () => {
      const begin = () => {
        const chapters = later<Chapter[]>();
        answer({
          getMangasChapters: () => chapters.answer,
          updateChapters: send("read"),
          batchChapterDownload: send("download"),
          deleteChapterDownloads: send("delete"),
        });
        const titles = new Set([7]);
        const fail = (err: unknown) => assert.fail(String(err));
        const actions = [
          libraryBatchActions.setRead(titles, true, fail),
          libraryBatchActions.downloadUnread(titles, fail),
          new LibraryScreenViewModel().deleteDownloads(titles),
        ];
        return async () => {
          chapters.arrive([chapter(1, false), chapter(2, true)]);
          await Promise.all(actions);
        };
      };

      it("goes through on the same server", async () => {
        await begin()();
        assert.deepEqual(sent.sort(), ["delete", "download", "read"]);
      });

      it("changes no chapters on another", async () => {
        const finish = begin();
        nextServer();
        await finish();
        assert.deepEqual(sent, []);
      });
    });

    it("migrates no more titles", async () => {
      const first = later<null>();
      const migrated: number[] = [];
      answer({
        getSourceList: async () => [],
        getMangas: async () => [manga(7, "Berserk"), manga(8, "Vinland Saga")],
        getChapters: async () => [],
        findMigrationMatch: async (title) => ({ manga: manga(title === "Berserk" ? 70 : 80, title), chapter_count: 1, latest_chapter: 1, latest_upload: null }),
        migrateManga: (from) => {
          migrated.push(from);
          return first.answer;
        },
      });
      const vm = new MigrationListViewModel([7, 8], ["1"]);
      await settled();
      const migrating = vm.migrateAll(true);
      nextServer();
      first.arrive(null);
      await migrating;
      assert.deepEqual(migrated, [7]);
      assert.equal(vm.progress.value, null);
      assert.deepEqual(toasts.map((it) => it.title), ["1 migrated, 1 failed"]);
    });

    it("doesn't migrate a title that still waits for its chapters", async () => {
      const chapters = later<Chapter[]>();
      const target = manga(70, "Berserk");
      answer({ getManga: async (id) => manga(id, "Berserk"), getChapters: async () => [], refreshChapters: () => chapters.answer, migrateManga: send("migrate") });
      const vm = new MigrationViewModel(7, null);
      vm.selectTarget(target);
      const migrating = vm.migrate(target, true);
      nextServer();
      chapters.arrive([]);
      await migrating;
      assert.deepEqual(sent, []);
      assert.equal(vm.running.value, false);
    });

    it("saves a chapter list's order only where it was changed", () => {
      answer({ chapterListView: () => never(), setChapterListOptions: send("options") });
      const kept = new MangaScreenViewModel(7);
      kept.setDisplay("NUMBER");
      kept.dispose();
      assert.deepEqual(sent, ["options"]);

      const left = new MangaScreenViewModel(7);
      left.setDisplay("NUMBER");
      nextServer();
      left.dispose();
      assert.deepEqual(sent, ["options"]);
    });

    it("loses its dialogs", () => {
      let open = 0;
      const show = (dismissible: boolean) => {
        const element = () => ({}) as Partial<HTMLElement> as HTMLElement;
        const release = pushOverlay({ root: element(), panel: element(), onEscape: dismissible ? () => close() : undefined });
        const close = () => {
          release();
          open--;
        };
        open++;
        return close;
      };
      store.switchTo("library");
      show(true);
      show(true);
      store.receiveSettings({ ...store.state.settings, auth_username: "someone" });
      assert.equal(open, 2);
      const finish = show(false);
      store.receiveSettings({ ...store.state.settings, server_url: "http://elsewhere.test" });
      assert.equal(open, 1);
      finish();
    });
  });
});
