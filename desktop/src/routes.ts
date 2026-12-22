import { N_ } from "./i18n";
import { renderDownloadsPage } from "./pages/downloads";
import { renderOfflinePage } from "./pages/offline";
import { renderCategoriesPage } from "./pages/categories";
import { renderHistoryPage } from "./pages/history";
import { renderLibraryPage } from "./pages/library";
import { renderMangaPage } from "./pages/manga";
import { renderMigrationConfigPage } from "./pages/migration/migration-config-screen";
import { renderMigrationListPage } from "./pages/migration/migration-list-screen";
import { renderMigrationMangaPage } from "./pages/migration/migration-manga-screen";
import { renderMigrationSearchPage } from "./pages/migration/migration-search-screen";
import { renderAboutPage } from "./pages/about";
import { renderLicensesPage } from "./pages/about/licenses";
import { renderMorePage } from "./pages/more";
import { renderTrackingSettingsPage } from "./pages/settings/tracking";
import { renderReaderPage } from "./pages/reader";
import { renderSchedulePage } from "./pages/schedule";
import { renderStatisticsPage } from "./pages/statistics";
import { renderBrowsePage } from "./pages/sources";
import { renderSourcePage } from "./pages/sources/browse";
import { renderSourceSettingsPage } from "./pages/sources/settings";
import { renderGlobalSearchPage } from "./pages/sources/globalsearch";
import { renderAdvancedSettingsPage } from "./pages/settings/advanced";
import { renderAppearanceSettingsPage } from "./pages/settings/appearance";
import { renderBackupSettingsPage } from "./pages/settings/backup";
import { renderSyncSettingsPage } from "./pages/settings/sync";
import { renderGeneralSettingsPage } from "./pages/settings/general";
import { renderKeyboardSettingsPage } from "./pages/settings/keyboard";
import { renderLibrarySettingsPage } from "./pages/settings/library";
import { renderReaderSettingsPage } from "./pages/settings/reader";
import { renderServerSettingsPage } from "./pages/settings/server";
import type { IconName } from "./utils/icons";

export type PageId =
  | "library"
  | "manga"
  | "reader"
  | "history"
  | "schedule"
  | "browse"
  | "source"
  | "source-settings"
  | "global-search"
  | "migration-manga"
  | "migration-config"
  | "migration-list"
  | "migration-search"
  | "more"
  | "settings-server"
  | "settings-general"
  | "settings-appearance"
  | "settings-reader"
  | "settings-library"
  | "settings-tracking"
  | "settings-backup"
  | "settings-sync"
  | "settings-advanced"
  | "settings-keyboard"
  | "categories"
  | "downloads"
  | "offline"
  | "statistics"
  | "about"
  | "licenses";

type PageRenderer = (container: HTMLElement, params: Record<string, string>) => void | Promise<void>;

interface RouteDef {
  id: PageId;
  render: PageRenderer;
  nav?: { label: string; icon: IconName; selectedIcon: IconName };
  parent?: PageId;
}

const ROUTES: RouteDef[] = [
  { id: "library", render: renderLibraryPage, nav: { label: N_("Library"), icon: "collections", selectedIcon: "collectionsFilled" } },
  { id: "history", render: renderHistoryPage, nav: { label: N_("History"), icon: "history", selectedIcon: "history" } },
  { id: "schedule", render: renderSchedulePage, nav: { label: N_("Schedule"), icon: "calendar", selectedIcon: "calendarFilled" } },
  { id: "browse", render: renderBrowsePage, nav: { label: N_("Browse"), icon: "explore", selectedIcon: "exploreFilled" } },
  { id: "more", render: renderMorePage, nav: { label: N_("More"), icon: "moreHoriz", selectedIcon: "moreHoriz" } },
  { id: "manga", render: renderMangaPage, parent: "library" },
  { id: "source", render: renderSourcePage, parent: "browse" },
  { id: "source-settings", render: renderSourceSettingsPage, parent: "browse" },
  { id: "global-search", render: renderGlobalSearchPage, parent: "browse" },
  { id: "migration-manga", render: renderMigrationMangaPage, parent: "browse" },
  { id: "migration-config", render: renderMigrationConfigPage, parent: "browse" },
  { id: "migration-list", render: renderMigrationListPage, parent: "browse" },
  { id: "migration-search", render: renderMigrationSearchPage, parent: "browse" },
  { id: "reader", render: renderReaderPage, parent: "library" },
  { id: "settings-server", render: renderServerSettingsPage, parent: "more" },
  { id: "settings-backup", render: renderBackupSettingsPage, parent: "more" },
  { id: "settings-sync", render: renderSyncSettingsPage, parent: "more" },
  { id: "settings-general", render: renderGeneralSettingsPage, parent: "more" },
  { id: "settings-appearance", render: renderAppearanceSettingsPage, parent: "more" },
  { id: "settings-reader", render: renderReaderSettingsPage, parent: "more" },
  { id: "settings-library", render: renderLibrarySettingsPage, parent: "more" },
  { id: "downloads", render: renderDownloadsPage, parent: "more" },
  { id: "offline", render: renderOfflinePage, parent: "more" },
  { id: "categories", render: renderCategoriesPage, parent: "more" },
  { id: "settings-advanced", render: renderAdvancedSettingsPage, parent: "more" },
  { id: "settings-keyboard", render: renderKeyboardSettingsPage, parent: "more" },
  { id: "statistics", render: renderStatisticsPage, parent: "more" },
  { id: "about", render: renderAboutPage, parent: "more" },
  { id: "licenses", render: renderLicensesPage, parent: "more" },
  { id: "settings-tracking", render: renderTrackingSettingsPage, parent: "more" },
];

export const routeById = new Map(ROUTES.map((r) => [r.id, r]));

export const navRoutes = ROUTES.filter((r) => r.nav);
