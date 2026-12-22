import { SETTING_BOUNDS, type AccountState, type Auth, type Proxy } from "../../api/bindings";
import { ipc } from "../../api/ipc";
import { openDialog } from "../../components/dialog";
import { formField as field, selectInput, settingRow, settingsSection, textInput } from "../../components/settings-form";
import { skeletonLines } from "../../components/skeleton";
import { toolbar } from "../../components/toolbar";
import { t, N_ } from "../../i18n";
import { accountChanged } from "../../state/server-scope";
import { store } from "../../state/store";
import type { Choices } from "../../utils/choices";
import { el, setText } from "../../utils/dom";
import { icon } from "../../utils/icons";
import { whileConnected } from "../../utils/lifecycle";
import { connectionHint } from "../../utils/connection-hint";
import { ServerSettings, serverSettingsItems } from "./server-host-settings";

const [NO_PORT, MAX_PORT] = SETTING_BOUNDS.server_port;

const AUTH_MODES: Choices<Auth> = [
  ["NONE", N_("No auth")],
  ["BASIC", N_("Basic auth")],
  ["SIMPLE", N_("Simple auth")],
  ["UI", N_("UI login")],
];

const PROXY_MODES: Choices<Proxy> = [
  ["NO_PROXY", N_("No Proxy")],
  ["HTTP_PROXY", N_("HTTP Proxy")],
  ["SOCKS_PROXY", N_("SOCKS Proxy")],
];

export function renderServerSettingsPage(host: HTMLElement): void {
  const s = store.state.settings;

  const statusIcon = el("span", { class: "status-icon" });
  const statusTitle = el("strong", {});
  const statusSub = el("span", { class: "muted" });
  let failure = "";
  const showDetails = () =>
    openDialog({ title: t("Details"), body: [el("pre", { class: "status-details" }, failure)], dismissText: t("Close") });
  const details = el("button", { class: "btn btn-text", type: "button", hidden: true, onClick: showDetails }, t("Details"));
  const retry = el("button", { class: "btn btn-text", type: "button", hidden: true, onClick: () => void check() }, t("Retry"));
  const retest = el(
    "button",
    { class: "icon-btn", type: "button", hidden: true, title: t("Test connection"), "aria-label": t("Test connection"), onClick: () => void check() },
    icon("refresh"),
  );
  const statusActions = el("div", { class: "status-actions" }, details, retry);
  const status = el("div", { class: "status-card" }, statusIcon, el("div", { class: "status-text" }, statusTitle, statusSub), retest, statusActions);
  let rejected = false;
  const setStatus = (state: "checking" | "ok" | "error" | "sign-in" | "idle", title: string, sub = "", error?: unknown) => {
    status.dataset.state = state;
    statusIcon.replaceChildren(icon(state === "ok" ? "checkCircle" : state === "checking" ? "refresh" : state === "idle" ? "errorOutline" : state === "sign-in" ? "lock" : "cloudOff"));
    setText(statusTitle, title);
    setText(statusSub, sub);
    failure = error === undefined ? "" : error instanceof Error ? error.message : String(error);
    details.hidden = retry.hidden = statusActions.hidden = failure === "";
    retest.hidden = state !== "ok";
    rejected = state === "sign-in";
    showAccount(account);
  };

  const url = textInput(s.server_url, { placeholder: t("192.168.1.5 or https://manga.example.com"), name: "server_url", label: t("Server URL") });
  const port = textInput(s.server_port ? String(s.server_port) : "", { placeholder: t("Auto"), name: "server_port", label: t("Port") });
  port.inputMode = "numeric";
  port.maxLength = 5;
  const prefix = textInput(s.server_path_prefix, { placeholder: t("Optional"), name: "server_path_prefix", label: t("Path prefix") });
  const fallback = textInput(s.server_fallback_url, { placeholder: t("Optional"), name: "server_fallback_url", label: t("Fallback URL") });
  const auth = selectInput(AUTH_MODES, s.auth, { label: t("Sign-in method"), name: "auth" });
  const username = textInput(s.auth_username, { name: "auth_username", label: t("Auth username") });
  const password = textInput("", { type: "password", name: "auth_password", label: t("Auth password"), placeholder: "" });
  const reveal = el("button", { class: "icon-btn", type: "button", title: t("Show password"), onClick: () => {
    password.type = password.type === "password" ? "text" : "password";
    reveal.replaceChildren(icon(password.type === "password" ? "eye" : "eyeOff"));
  } }, icon("eye"));
  const saveButton = el("button", { class: "btn btn-filled", type: "submit" }, t("Save & connect"));
  const resetButton = el("button", { class: "btn btn-text", type: "button" }, t("Reset"));
  const signIn = el("button", { class: "btn btn-tonal", type: "button" }, t("Sign in"));
  const signOut = el("button", { class: "btn btn-text", hidden: true, type: "button" }, t("Sign out"));
  const accountLine = el("span", { class: "form-hint" });
  const accountActions = el("div", { class: "form-actions" }, accountLine, el("span", { class: "spacer" }), signOut, signIn);

  const proxy = selectInput(PROXY_MODES, s.proxy, { label: t("Proxy access to the server"), name: "proxy" });
  const proxyHost = textInput(s.proxy_host, { placeholder: "127.0.0.1", name: "proxy_host", label: t("Host") });
  const proxyPort = textInput(s.proxy_port ? String(s.proxy_port) : "", { placeholder: "1080", name: "proxy_port", label: t("Port") });

  const credentialRows = el("div", { class: "form-grid" }, field(t("Auth username"), username), field(t("Auth password"), el("div", { class: "input-row" }, password, reveal)));
  const proxyRows = el("div", { class: "form-grid" }, field(t("Host"), proxyHost), field(t("Port"), proxyPort));
  const syncVisibility = () => {
    credentialRows.hidden = auth.value === "NONE";
    signIn.hidden = auth.value === "NONE";
    proxyRows.hidden = proxy.value === "NO_PROXY";
    accountActions.hidden = auth.value === "NONE" && signOut.hidden;
  };
  auth.addEventListener("change", syncVisibility);
  proxy.addEventListener("change", syncVisibility);
  syncVisibility();

  let account: AccountState = { has_session: false, has_password: false };
  function showAccount(next: AccountState): void {
    account = next;
    const signedIn = next.has_session || next.has_password;
    const name = store.state.settings.auth_username;
    signOut.hidden = !signedIn;
    accountLine.classList.toggle("error", rejected && signedIn);
    setText(accountLine, !signedIn ? "" : rejected ? t("Your session expired. Sign in again") : name ? t("Signed in as {name}", { name }) : t("Signed in"));
    syncVisibility();
  }

  const hostSection = el("section", { class: "settings-card" });
  let disposeHost: () => void = () => {};
  const showHost = (state: "loading" | "unavailable" | ServerSettings) => {
    disposeHost();
    disposeHost = () => {};
    const title = el("h2", {}, t("Suwayomi-Server settings"));
    if (state === "loading") {
      hostSection.replaceChildren(title, skeletonLines(4));
    } else if (state === "unavailable") {
      const row = settingRow(t("Server settings unavailable"), t("Connect and sign in above to edit them"));
      row.setEnabled(false);
      hostSection.replaceChildren(title, row.node);
    } else {
      const items = serverSettingsItems(state);
      disposeHost = items.dispose;
      hostSection.replaceChildren(title, ...items.nodes);
    }
  };
  let checks = 0;

  const check = async () => {
    const run = ++checks;
    if (!store.state.serverConfigured) {
      setStatus("idle", t("No server yet"), t("Add the address of your Suwayomi server"));
      showHost("unavailable");
      return;
    }
    setStatus("checking", t("Connecting…"), t("Checking the server address"));
    showHost("loading");
    try {
      const about = await ipc.checkConnection();
      const settings = await ipc.getServerSettings();
      if (run !== checks) return;
      showHost(new ServerSettings(settings));
      setStatus("ok", t("Connected"), `${about.name} ${about.version}`);
    } catch (err) {
      if (run !== checks) return;
      showHost("unavailable");
      const hint = connectionHint(err);
      setStatus(hint.kind === "Unauthorized" ? "sign-in" : "error", hint.title, hint.detail, err);
    }
  };

  const testButton = el("button", { class: "btn btn-tonal", type: "button", onClick: () => void check() }, t("Test connection"));
  const urlHint = el("span", { class: "form-hint" });
  const portHint = el("span", { class: "form-hint error", hidden: true }, t("Use a port between {min} and {max}, or leave it empty to detect it", { min: NO_PORT + 1, max: MAX_PORT }));
  const fallbackHelp = t("Used when the server URL can't be reached, e.g. a WireGuard address for a LAN server");
  const fallbackHint = el("span", { class: "form-hint" }, fallbackHelp);
  const typedPort = (): number | null => {
    const text = port.value.trim();
    if (text === "") return NO_PORT;
    const n = Number(text);
    return Number.isInteger(n) && n > NO_PORT && n <= MAX_PORT ? n : null;
  };
  let addressValid = true;
  let checksTyped = 0;
  const checkTyped = async () => {
    const run = ++checksTyped;
    const portNumber = typedPort();
    port.setAttribute("aria-invalid", String(portNumber === null));
    portHint.hidden = portNumber !== null;
    const result = portNumber === null ? null : await ipc.checkServerAddress(url.value, portNumber, prefix.value, fallback.value);
    if (run !== checksTyped) return;
    const blank = url.value.trim() === "";
    const badUrl = result !== null && result.resolved === null && !blank;
    url.setAttribute("aria-invalid", String(badUrl));
    urlHint.classList.toggle("error", badUrl);
    setText(urlHint, result?.resolved ? t("Connects to {url}", { url: result.resolved }) : badUrl ? t("Not a valid http(s) address, e.g. 192.168.1.5 or https://manga.example.com") : "");
    const fallbackOk = result === null || result.fallback_valid || fallback.value.trim() === "";
    fallback.setAttribute("aria-invalid", String(!fallbackOk));
    fallbackHint.classList.toggle("error", !fallbackOk);
    setText(fallbackHint, fallbackOk ? fallbackHelp : t("Not a valid http(s) address, fallback disabled"));
    addressValid = result !== null && result.resolved !== null && result.fallback_valid;
    syncTest();
  };
  const reset = () => {
    const saved = store.state.settings;
    url.value = saved.server_url;
    port.value = saved.server_port ? String(saved.server_port) : "";
    prefix.value = saved.server_path_prefix;
    fallback.value = saved.server_fallback_url;
    auth.value = saved.auth;
    username.value = saved.auth_username;
    password.value = "";
    proxy.value = saved.proxy;
    proxyHost.value = saved.proxy_host;
    proxyPort.value = saved.proxy_port ? String(saved.proxy_port) : "";
    syncVisibility();
    void checkTyped();
  };
  resetButton.addEventListener("click", reset);
  const syncTest = () => {
    const saved = store.state.settings;
    const number = (input: HTMLInputElement) => (input.value.trim() === "" ? NO_PORT : Number(input.value.trim()));
    const same =
      url.value.trim() === saved.server_url &&
      number(port) === saved.server_port &&
      prefix.value.trim() === saved.server_path_prefix &&
      fallback.value.trim() === saved.server_fallback_url &&
      auth.value === saved.auth &&
      username.value.trim() === saved.auth_username &&
      password.value === "" &&
      proxy.value === saved.proxy &&
      proxyHost.value.trim() === saved.proxy_host &&
      number(proxyPort) === saved.proxy_port;
    testButton.hidden = !same;
    testButton.disabled = !addressValid;
    resetButton.hidden = saveButton.hidden = same;
    saveButton.disabled = saving || !addressValid;
  };

  let saving = false;
  const save = async () => {
    if (saving || !addressValid) return;
    const typed = typedPort();
    if (typed === null) {
      port.focus();
      return;
    }
    const portNumber = typed === NO_PORT ? null : typed;
    saving = true;
    saveButton.disabled = true;
    signIn.disabled = true;
    setStatus("checking", t("Connecting…"), t("Checking the server address"));
    try {
      const proxyPortNumber = Number(proxyPort.value.trim() || NO_PORT);
      const saved = await ipc.saveConnection({
        server_url: url.value,
        server_port: portNumber,
        server_path_prefix: prefix.value,
        server_fallback_url: fallback.value,
        auth: auth.value as Auth,
        auth_username: username.value,
        proxy: proxy.value as Proxy,
        proxy_host: proxyHost.value,
        proxy_port: Number.isInteger(proxyPortNumber) ? Math.min(MAX_PORT, Math.max(NO_PORT, proxyPortNumber)) : NO_PORT,
      });
      port.value = saved.server_port ? String(saved.server_port) : "";
      store.set("serverConfigured", saved.server_configured);
      showAccount(saved.account);
      if (!saved.server_configured) {
        setStatus("error", t("Invalid server address"), t("Not a valid http(s) address, e.g. 192.168.1.5 or https://manga.example.com"));
        return;
      }
      if (password.value && auth.value !== "NONE") {
        const account = await ipc.signIn(username.value, password.value);
        accountChanged();
        showAccount(account);
        password.value = "";
      }
      await check();
    } catch (err) {
      const hint = connectionHint(err);
      setStatus("error", hint.title, hint.detail, err);
    } finally {
      saving = false;
      saveButton.disabled = false;
      signIn.disabled = false;
      syncTest();
    }
  };

  signIn.addEventListener("click", async () => {
    if (!password.value) {
      password.focus();
      return;
    }
    await save();
  });
  signOut.addEventListener("click", async () => {
    if (signOut.disabled) return;
    signOut.disabled = true;
    try {
      const account = await ipc.signOut();
      accountChanged();
      showAccount(account);
    } catch (err) {
      const hint = connectionHint(err);
      setStatus("error", hint.title, hint.detail, err);
      return;
    } finally {
      signOut.disabled = false;
    }
    await check();
  });

  const form = el(
    "form",
    { class: "settings-stack", onSubmit: (ev: Event) => (ev.preventDefault(), void save()) },
    status,
    settingsSection(
      t("Connection"),
      field(t("Server URL"), url, urlHint),
      el("div", { class: "form-grid" }, field(t("Port"), port, portHint), field(t("Path prefix"), prefix)),
      field(t("Fallback URL"), fallback, fallbackHint),
    ),
    settingsSection(t("Server authentication"), field(t("Sign-in method"), auth), credentialRows, accountActions),
    settingsSection(t("Proxy"), field(t("Proxy access to the server"), proxy), proxyRows),
    el("div", { class: "form-actions" }, testButton, resetButton, saveButton),
  );
  port.addEventListener("input", () => {
    const digits = port.value.replace(/\D/g, "").slice(0, 5);
    if (digits !== port.value) port.value = digits;
  });
  for (const input of [url, port, prefix, fallback]) input.addEventListener("input", () => void checkTyped());
  form.addEventListener("input", syncTest);
  form.addEventListener("change", syncTest);
  syncTest();
  void checkTyped();

  host.append(toolbar({ title: t("Server Settings"), back: true }).root, el("div", { class: "page-scroll" }, el("div", { class: "settings-form" }, form, hostSection)));
  whileConnected(
    host,
    () => disposeHost(),
    store.select(
      (st) =>
        [
          st.settings.server_url,
          st.settings.server_port,
          st.settings.server_path_prefix,
          st.settings.server_fallback_url,
          st.settings.auth,
          st.settings.auth_username,
          st.settings.proxy,
          st.settings.proxy_host,
          st.settings.proxy_port,
        ] as const,
      () => void checkTyped(),
    ),
  );
  void ipc.accountState().then(showAccount);
  void check();
}
