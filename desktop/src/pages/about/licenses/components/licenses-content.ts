import { ipc } from "../../../../api/ipc";
import licenseTextsUrl from "../../../../assets/license-texts.json?url";
import { errorToast } from "../../../../components/connection-error";
import { openDialog } from "../../../../components/dialog";
import { t } from "../../../../i18n";
import { el } from "../../../../utils/dom";

interface LicenseFile {
  name: string;
  text: number;
}

export interface Library {
  name: string;
  version: string;
  license: string;
  url: string;
  kind: "rust" | "npm" | "font" | "icons";
  files: LicenseFile[];
}

let texts: Promise<string[]> | null = null;

function licenseTexts(): Promise<string[]> {
  texts ??= fetch(licenseTextsUrl)
    .then((response) => response.json() as Promise<string[]>)
    .catch((err: unknown) => {
      texts = null;
      throw err;
    });
  return texts;
}

async function openLicenseDialog(library: Library): Promise<void> {
  let all: string[];
  try {
    all = await licenseTexts();
  } catch (err) {
    errorToast(err, t("Couldn't load the license texts"));
    return;
  }
  openDialog({
    title: `${library.name} ${library.version}`,
    class: "license-dialog",
    body: [
      el("span", { class: "chip" }, library.license),
      ...library.files.flatMap((file) => [el("h3", { class: "license-file" }, file.name), el("pre", { class: "license-text" }, all[file.text] ?? "")]),
    ],
    neutral: { label: t("Website"), onClick: () => void ipc.openUrl(library.url) },
    dismissText: t("Close"),
  });
}

function kindLabel(kind: Library["kind"]): string {
  if (kind === "rust") return t("Rust crate");
  if (kind === "npm") return t("npm package");
  if (kind === "icons") return t("Icon set");
  return t("Font");
}

function libraryItem(library: Library): HTMLElement {
  return el(
    "button",
    { class: "library-item", title: library.url, onClick: () => void openLicenseDialog(library) },
    el("span", { class: "library-head" }, el("span", { class: "library-name" }, library.name), el("span", { class: "library-version" }, library.version)),
    el("span", { class: "library-meta" }, el("span", { class: "chip" }, library.license), el("span", { class: "muted small" }, kindLabel(library.kind))),
  );
}

function section(title: string, libraries: Library[]): HTMLElement {
  return el("section", { class: "credits" }, el("h2", { class: "section-title" }, title), ...libraries.map(libraryItem));
}

function librariesSkeleton(): HTMLElement {
  return el(
    "section",
    { class: "credits skeleton", "aria-busy": "true" },
    ...Array.from({ length: 6 }, () => el("span", { class: "library-item" }, el("span", { class: "shimmer line" }), el("span", { class: "shimmer line short" }))),
  );
}

export function licensesContent(libraries: Library[] | null, header: HTMLElement[]): HTMLElement {
  if (!libraries) return el("div", { class: "licenses" }, ...header, librariesSkeleton());
  return el(
    "div",
    { class: "licenses" },
    ...header,
    section(
      t("Fonts"),
      libraries.filter((library) => library.kind === "font"),
    ),
    section(
      t("Libraries"),
      libraries.filter((library) => library.kind !== "font"),
    ),
  );
}
