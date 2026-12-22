import assert from "node:assert/strict";
import { describe, it } from "node:test";
import { extensionItems, type ExtensionUI } from "../src/pages/extensions/view-model";
import { extension } from "./fixtures";

const lines = (items: ExtensionUI[]): string[] =>
  items.map((item) => (item.kind === "header" ? `# ${item.header}` : `${item.extension.name}${item.isWorking ? " *" : ""}`));

const LIST = [
  extension("Mangadex", "all", { installed: true }),
  extension("Comick", "all", { installed: true, has_update: true }),
  extension("Asura", "en", { installed: true, has_update: true }),
  extension("Old Reader", "en", { installed: true, obsolete: true, has_update: true }),
  extension("Bato", "all"),
  extension("Rawkuma", "ja"),
  extension("Manga Plus", "en"),
  extension("Kagane", "en"),
  extension("Lermanga", "pt-BR"),
];

describe("extensionItems", () => {
  it("lists updates, then installed (obsolete first), then the rest by language with All first", () => {
    assert.deepEqual(lines(extensionItems(LIST, ["all", "en", "ja"], "", [])), [
      "# Updates available (2)",
      "Asura",
      "Comick",
      "# Installed",
      "Old Reader",
      "Mangadex",
      "# Available · All",
      "Bato",
      "# Available · English",
      "Kagane",
      "Manga Plus",
      "# Available · Japanese",
      "Rawkuma",
    ]);
  });

  it("shows only the enabled languages and counts one update in the singular", () => {
    assert.deepEqual(lines(extensionItems(LIST, ["en"], "", [])), [
      "# Update available (1)",
      "Asura",
      "# Installed",
      "Old Reader",
      "# Available · English",
      "Kagane",
      "Manga Plus",
    ]);
  });

  it("keeps the extensions whose name holds every word of the query, in any case", () => {
    assert.deepEqual(lines(extensionItems(LIST, ["all", "en", "ja", "pt-BR"], "  MANGA  plus ", [])), ["# Available · English", "Manga Plus"]);
    assert.deepEqual(extensionItems(LIST, ["all"], "nothing like it", []), []);
  });

  it("marks the extensions being installed or updated", () => {
    const working = [LIST[1].pkg_name];
    assert.deepEqual(lines(extensionItems(LIST, ["all"], "", working)).slice(0, 2), ["# Update available (1)", "Comick *"]);
  });
});
