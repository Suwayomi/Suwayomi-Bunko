import { openDialog } from "../../components/dialog";
import { toolbar } from "../../components/toolbar";
import { N_, t } from "../../i18n";
import {
  ALL_KEY_ACTIONS,
  KEY_ACTIONS,
  KEY_GROUPS,
  bindingsOf,
  comboLabel,
  comboOf,
  conflictOf,
  isCustomized,
  recorderVerdict,
  resetBindings,
  setBindings,
  type KeyAction,
  type KeyGroup,
} from "../../state/key-bindings";
import { store } from "../../state/store";
import { el } from "../../utils/dom";
import { icon } from "../../utils/icons";
import { whileConnected } from "../../utils/lifecycle";

const GROUP_HINTS: Partial<Record<KeyGroup, string>> = {
  general: N_("Where a screen, a list or the reader uses the same key, theirs comes first."),
  lists: N_("On a focused row: categories, the download queue, history and offline chapters."),
  reader: N_("Arrow keys pan a zoomed page instead of turning it."),
};

const FIXED_KEYS: ReadonlyArray<[string, string]> = [
  [N_("Enter / Space"), N_("Open the focused item")],
  [N_("Esc"), N_("Close a dialog, a menu or a search field")],
  [N_("Menu / Shift + F10"), N_("Open the focused row's menu")],
  [N_("Ctrl + click"), N_("Select or deselect a title or chapter")],
  [N_("Shift + click / right-click"), N_("Select a range")],
  [N_("Ctrl + scroll"), N_("Resize the covers, or zoom a page in the reader")],
];

interface ActionRow {
  node: HTMLElement;
  sync(recording: KeyAction | null): void;
  focusAdd(): void;
}

export function renderKeyboardSettingsPage(host: HTMLElement): void {
  let recording: KeyAction | null = null;
  const rows = new Map<KeyAction, ActionRow>();
  const syncAll = () => rows.forEach((row) => row.sync(recording));
  const record = (action: KeyAction | null) => {
    const was = recording;
    recording = action;
    if (was) rows.get(was)?.sync(recording);
    if (action) rows.get(action)?.sync(recording);
  };

  const assign = (action: KeyAction, combo: string) => {
    const keys = bindingsOf(action);
    if (keys.includes(combo)) return;
    const other = conflictOf(action, combo);
    if (!other) return setBindings({ [action]: [...keys, combo] });
    openDialog({
      title: t("Key already in use"),
      body: [el("p", {}, t("{key} is already set for “{action}”. Use it here instead?", { key: comboLabel(combo), action: t(KEY_ACTIONS[other].label) }))],
      confirm: {
        label: t("Replace"),
        onClick: () => setBindings({ [other]: bindingsOf(other).filter((c) => c !== combo), [action]: [...bindingsOf(action), combo] }),
      },
      dismissText: t("Cancel"),
    });
  };

  const actionRow = (action: KeyAction): ActionRow => {
    const label = t(KEY_ACTIONS[action].label);
    const none = el("span", { class: "setting-hint" }, t("No keys"));
    const chips = el("span", { class: "key-binding-chips" });
    const add = el(
      "button",
      { class: "icon-btn key-binding-add", title: t("Add a key"), "aria-label": t("Add a key to {action}", { action: label }), onClick: () => record(action) },
      icon("add"),
    );
    const recorder = el(
      "button",
      {
        class: "key-chip recording",
        "aria-label": t("Press the new keys for {action}", { action: label }),
        onKeydown: (ev: KeyboardEvent) => {
          const combo = comboOf(ev);
          const verdict = combo ? recorderVerdict(action, combo) : null;
          if (verdict === "pass") return;
          ev.preventDefault();
          ev.stopPropagation();
          if (!combo || verdict === "refuse") return;
          record(null);
          row.focusAdd();
          if (verdict === "assign") assign(action, combo);
        },
        onBlur: () => {
          if (recording === action) record(null);
        },
      },
      t("Press keys…"),
    );
    const reset = el(
      "button",
      {
        class: "icon-btn key-binding-reset",
        title: t("Reset to default"),
        "aria-label": t("Reset {action} to default", { action: label }),
        onClick: () => {
          row.focusAdd();
          resetBindings(action);
        },
      },
      icon("refresh"),
    );
    let shown: readonly string[] | null = null;
    const chip = (combo: string, keys: readonly string[]) =>
      el(
        "span",
        { class: "key-chip" },
        el("kbd", {}, comboLabel(combo)),
        el(
          "button",
          {
            class: "key-chip-remove",
            title: t("Remove"),
            "aria-label": t("Remove {key} from {action}", { key: comboLabel(combo), action: label }),
            onClick: () => {
              row.focusAdd();
              setBindings({ [action]: keys.filter((c) => c !== combo) });
            },
          },
          icon("close"),
        ),
      );
    const row: ActionRow = {
      node: el(
        "div",
        { class: "setting-row key-binding-row", "data-action": action },
        el("div", { class: "setting-text" }, el("span", { class: "setting-label" }, label), none),
        el("div", { class: "setting-control key-binding-keys" }, chips, add, reset),
      ),
      sync(now) {
        const keys = bindingsOf(action);
        if (keys !== shown) {
          shown = keys;
          chips.replaceChildren(...keys.map((combo) => chip(combo, keys)));
          none.hidden = keys.length > 0;
        }
        if (now === action && !recorder.isConnected) {
          add.replaceWith(recorder);
          recorder.focus();
        } else if (now !== action && recorder.isConnected) {
          const focused = document.activeElement === recorder;
          recorder.replaceWith(add);
          if (focused) add.focus();
        }
        const customized = isCustomized(action);
        reset.classList.toggle("invisible", !customized);
        reset.disabled = !customized;
      },
      focusAdd() {
        if (add.isConnected) add.focus();
      },
    };
    row.sync(recording);
    rows.set(action, row);
    return row;
  };

  const body = el(
    "div",
    { class: "settings-form" },
    ...KEY_GROUPS.map(([group, title]) => {
      const hint = GROUP_HINTS[group];
      return el(
        "section",
        { class: "settings-card" },
        el("h2", {}, t(title)),
        hint ? el("p", { class: "setting-hint" }, t(hint)) : null,
        ...ALL_KEY_ACTIONS.filter((a) => KEY_ACTIONS[a].group === group).map((action) => actionRow(action).node),
      );
    }),
    el(
      "section",
      { class: "settings-card" },
      el("h2", {}, t("Fixed keys")),
      ...FIXED_KEYS.map(([keys, what]) => el("div", { class: "setting-row fixed-key-row" }, el("span", { class: "setting-label" }, t(what)), el("kbd", {}, t(keys)))),
    ),
  );

  const resetAll = () =>
    openDialog({
      title: t("Reset all shortcuts?"),
      body: [el("p", {}, t("Every shortcut goes back to its default keys."))],
      confirm: { label: t("Reset"), onClick: () => resetBindings() },
      dismissText: t("Cancel"),
    });

  whileConnected(host, store.select((s) => [s.settings.key_bindings] as const, syncAll));
  host.append(
    toolbar({ title: t("Keyboard shortcuts"), back: true, actions: [{ icon: "refresh", label: t("Reset all"), onClick: resetAll }] }).root,
    el("div", { class: "page-scroll" }, body),
  );
}
