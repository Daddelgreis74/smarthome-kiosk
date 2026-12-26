// State
let apiPassword = "";
let pollingTimer = null;
let logsAutoTimer = null;
let currentLang = localStorage.getItem("kiosk_web_lang") || "de";
let currentTheme = localStorage.getItem("kiosk_web_theme") || "dark";
let selectedMethod = "fake";
let activeLogLevel = "ALL";
let parsedLogEntries = [];
let latestFullReport = "";

const translations = {
    de: {
        login_title: "Smarthome Kiosk",
        login_subtitle: "Gib das API-Passwort ein, um die Tablet-Konsole zu entsperren.",
        login_btn: "Anmelden",
        status_connected: "Verbunden",
        status_offline: "Getrennt",
        logout_btn: "Abmelden",
        nav_overview: "Übersicht & Steuerung",
        nav_settings: "Einstellungen",
        nav_logs: "Konsole & Logs",
        mnav_overview: "Steuerung",
        mnav_settings: "Einstellungen",
        mnav_logs: "Konsole",
        sb_app: "App",
        hdr_overview: "Übersicht & Steuerung",
        hdr_settings: "Einstellungen",
        hdr_logs: "Konsole & Diagnose",
        kpi_display: "Display",
        kpi_battery: "Batterie",
        kpi_ram: "Speicher (RAM)",
        kpi_system: "System",
        ctrl_display_title: "Display & WebView",
        ctrl_display_desc: "Bildschirm steuern oder Dashboard neu laden",
        btn_screen_on: "Display Ein",
        btn_screen_off: "Display Aus",
        btn_reload_wv: "WebView neu laden",
        ctrl_vol_title: "Medienlautstärke",
        ctrl_vol_desc: "Tablet-Ausgabe (STREAM_MUSIC)",
        btn_mute: "Stumm",
        grp_services: "Aktive Dienste",
        row_motion: "Kamera-Bewegungserkennung",
        set_grp_dash: "Dashboard & Sicherheit",
        set_url_label: "Dashboard Server URL",
        set_ssl_title: "SSL-Fehler ignorieren",
        set_ssl_desc: "Selbstsignierte Zertifikate im lokalen Netz erlauben",
        set_pin_title: "PIN-Schutz für Tablet-Menü",
        set_pin_desc: "Einstellungsmenü am Tablet mit PIN schützen",
        set_grp_kiosk: "Display & Kiosk-Modus",
        set_lock_title: "Kiosk-Lock-Modus",
        set_lock_desc: "Sperrt Zurück-Taste und App-Wechsel",
        set_method_title: "Ausschalt-Methode",
        set_method_desc: "Verhalten bei Inaktivitäts-Timeout",
        method_fake: "Schwarzbild",
        method_system: "System",
        method_admin: "Admin",
        set_timeout_label: "Display-Timeout (Minuten, 0 = Nie)",
        set_grp_motion: "Bewegungserkennung",
        set_motion_title: "Frontkamera-Erkennung",
        set_motion_desc: "Weckt Display bei Bewegung vor dem Tablet",
        set_sens_label: "Empfindlichkeit",
        btn_save_settings: "Einstellungen sichern",
        btn_refresh: "Aktualisieren",
        btn_copy: "Kopieren",
        btn_clear: "Löschen",
        lvl_all: "Alle",
        lvl_error: "Fehler",
        lvl_warn: "Warnung",
        toast_settings_saved: "Einstellungen gesichert!",
        toast_cmd_success: "Befehl ausgeführt.",
        toast_cmd_error: "Fehler bei der Ausführung.",
        toast_login_error: "Ungültiges API-Passwort oder Verbindung fehlgeschlagen.",
        toast_logs_copied: "Diagnose-Bericht kopiert!",
        toast_logs_cleared: "Logs auf dem Tablet gelöscht."
    },
    en: {
        login_title: "Smarthome Kiosk",
        login_subtitle: "Enter the API password to unlock the tablet console.",
        login_btn: "Sign In",
        status_connected: "Connected",
        status_offline: "Disconnected",
        logout_btn: "Sign Out",
        nav_overview: "Overview & Controls",
        nav_settings: "Settings",
        nav_logs: "Console & Logs",
        mnav_overview: "Controls",
        mnav_settings: "Settings",
        mnav_logs: "Console",
        sb_app: "App",
        hdr_overview: "Overview & Controls",
        hdr_settings: "Settings",
        hdr_logs: "Console & Diagnostics",
        kpi_display: "Display",
        kpi_battery: "Battery",
        kpi_ram: "Memory (RAM)",
        kpi_system: "System",
        ctrl_display_title: "Display & WebView",
        ctrl_display_desc: "Control tablet screen or reload dashboard",
        btn_screen_on: "Screen On",
        btn_screen_off: "Screen Off",
        btn_reload_wv: "Reload WebView",
        ctrl_vol_title: "Media Volume",
        ctrl_vol_desc: "Tablet output (STREAM_MUSIC)",
        btn_mute: "Mute",
        grp_services: "Active Services",
        row_motion: "Camera Motion Detection",
        set_grp_dash: "Dashboard & Security",
        set_url_label: "Dashboard Server URL",
        set_ssl_title: "Ignore SSL Errors",
        set_ssl_desc: "Allow self-signed certificates on local network",
        set_pin_title: "PIN Protection for Tablet Menu",
        set_pin_desc: "Protect on-device settings menu with PIN",
        set_grp_kiosk: "Display & Kiosk Mode",
        set_lock_title: "Kiosk Lock Mode",
        set_lock_desc: "Locks back button and app switching",
        set_method_title: "Screen Off Method",
        set_method_desc: "Behavior on inactivity timeout",
        method_fake: "Black Screen",
        method_system: "System",
        method_admin: "Admin",
        set_timeout_label: "Screen Timeout (minutes, 0 = Never)",
        set_grp_motion: "Motion Detection",
        set_motion_title: "Front Camera Detection",
        set_motion_desc: "Wakes display on motion in front of tablet",
        set_sens_label: "Sensitivity",
        btn_save_settings: "Save Settings",
        btn_refresh: "Refresh",
        btn_copy: "Copy",
        btn_clear: "Clear",
        lvl_all: "All",
        lvl_error: "Error",
        lvl_warn: "Warning",
        toast_settings_saved: "Settings saved!",
        toast_cmd_success: "Command executed.",
        toast_cmd_error: "Error executing command.",
        toast_login_error: "Invalid API password or connection failed.",
        toast_logs_copied: "Diagnostic report copied!",
        toast_logs_cleared: "Logs cleared on tablet."
    }
};

// Elements
const loginScreen = document.getElementById("login-screen");
const dashboardPanel = document.getElementById("dashboard-panel");
const mobileNav = document.getElementById("mobile-nav");
const passwordInput = document.getElementById("api-password");
const loginBtn = document.getElementById("login-btn");
const loginError = document.getElementById("login-error");
const logoutBtn = document.getElementById("logout-btn");
const loginLangBtn = document.getElementById("login-lang-btn");
const langToggleBtn = document.getElementById("lang-toggle-btn");
const loginThemeBtn = document.getElementById("login-theme-btn");
const themeToggleBtn = document.getElementById("theme-toggle-btn");
const toast = document.getElementById("toast");

// Telemetry Elements
const connBadge = document.getElementById("conn-badge");
const connText = document.getElementById("conn-text");
const latencyVal = document.getElementById("latency-val");
const topbarDeviceInfo = document.getElementById("topbar-device-info");
const sidebarModel = document.getElementById("sidebar-model");
const sbVersion = document.getElementById("sb-version");
const sbAndroid = document.getElementById("sb-android");
const hdrModelBadge = document.getElementById("hdr-model-badge");

const statScreenPill = document.getElementById("stat-screen-pill");
const statScreen = document.getElementById("stat-screen");
const statScreenMethod = document.getElementById("stat-screen-method");
const statBattery = document.getElementById("stat-battery");
const batteryBar = document.getElementById("battery-bar");
const chargingBadge = document.getElementById("charging-badge");
const statRam = document.getElementById("stat-ram");
const statRamPct = document.getElementById("stat-ram-pct");
const ramBar = document.getElementById("ram-bar");
const statVersion = document.getElementById("stat-version");
const statLatencyKpi = document.getElementById("stat-latency-kpi");
const statMdns = document.getElementById("stat-mdns");

const tblUrl = document.getElementById("tbl-url");
const tblKiosk = document.getElementById("tbl-kiosk");
const tblMotion = document.getElementById("tbl-motion");

// Controls
const screenOnBtn = document.getElementById("screen-on-btn");
const screenOffBtn = document.getElementById("screen-off-btn");
const reloadWebviewBtn = document.getElementById("reload-webview-btn");
const volumeSlider = document.getElementById("volume-slider");
const volumeVal = document.getElementById("volume-val");

// Settings
const kioskUrlInput = document.getElementById("kiosk-url-input");
const kioskSslCheckbox = document.getElementById("kiosk-ssl-checkbox");
const kioskPinCheckbox = document.getElementById("kiosk-pin-checkbox");
const kioskLockCheckbox = document.getElementById("kiosk-lock-checkbox");
const kioskTimeoutInput = document.getElementById("kiosk-timeout-input");
const kioskMotionCheckbox = document.getElementById("kiosk-motion-checkbox");
const kioskSensSlider = document.getElementById("kiosk-sens-slider");
const kioskSensVal = document.getElementById("kiosk-sens-val");
const saveSettingsBtn = document.getElementById("save-settings-btn");

// Logs
const logsAutoRefresh = document.getElementById("logs-autorefresh");
const loadLogsBtn = document.getElementById("load-logs-btn");
const copyLogsBtn = document.getElementById("copy-logs-btn");
const downloadLogsBtn = document.getElementById("download-logs-btn");
const clearLogsBtn = document.getElementById("clear-logs-btn");
const logsSearch = document.getElementById("logs-search");
const logsViewer = document.getElementById("logs-viewer");

function applyTheme(theme) {
    currentTheme = theme;
    localStorage.setItem("kiosk_web_theme", theme);
    const isLight = theme === "light";
    document.body.classList.toggle("light-mode", isLight);
    const label = isLight ? "🌙 Dark" : "☀️ Light";
    if (themeToggleBtn) themeToggleBtn.textContent = label;
    if (loginThemeBtn) loginThemeBtn.textContent = label;
}

function applyLanguage(lang) {
    currentLang = lang;
    localStorage.setItem("kiosk_web_lang", lang);
    const dict = translations[lang] || translations.de;
    document.querySelectorAll("[data-i18n]").forEach(el => {
        const key = el.getAttribute("data-i18n");
        if (dict[key]) el.textContent = dict[key];
    });
    const nextLangLabel = lang === "de" ? "EN" : "DE";
    if (loginLangBtn) loginLangBtn.textContent = nextLangLabel;
    if (langToggleBtn) langToggleBtn.textContent = nextLangLabel;
}

function switchView(viewName) {
    ["overview", "settings", "logs"].forEach(v => {
        const sec = document.getElementById("view-" + v);
        if (sec) sec.classList.toggle("hidden", v !== viewName);
    });
    document.querySelectorAll(".nav-btn, .mnav-btn").forEach(btn => {
        btn.classList.toggle("active", btn.getAttribute("data-nav") === viewName);
    });
    if (viewName === "logs" && !latestFullReport) {
        loadLogs();
    }
}

document.addEventListener("DOMContentLoaded", () => {
    applyTheme(currentTheme);
    applyLanguage(currentLang);

    if (loginLangBtn) loginLangBtn.addEventListener("click", () => applyLanguage(currentLang === "de" ? "en" : "de"));
    if (langToggleBtn) langToggleBtn.addEventListener("click", () => applyLanguage(currentLang === "de" ? "en" : "de"));
    if (loginThemeBtn) loginThemeBtn.addEventListener("click", () => applyTheme(currentTheme === "dark" ? "light" : "dark"));
    if (themeToggleBtn) themeToggleBtn.addEventListener("click", () => applyTheme(currentTheme === "dark" ? "light" : "dark"));

    document.querySelectorAll("[data-nav]").forEach(btn => {
        btn.addEventListener("click", () => switchView(btn.getAttribute("data-nav")));
    });

    const savedPassword = localStorage.getItem("kiosk_api_password");
    if (savedPassword) {
        apiPassword = savedPassword;
        testConnection(savedPassword);
    } else {
        showLogin();
    }
});

loginBtn.addEventListener("click", performLogin);
passwordInput.addEventListener("keypress", e => { if (e.key === "Enter") performLogin(); });
logoutBtn.addEventListener("click", performLogout);

screenOnBtn.addEventListener("click", () => sendCommand("/api/screen/on"));
screenOffBtn.addEventListener("click", () => sendCommand("/api/screen/off"));
reloadWebviewBtn.addEventListener("click", () => sendCommand("/api/webview/reload"));

volumeSlider.addEventListener("input", e => { volumeVal.textContent = e.target.value + " %"; });
volumeSlider.addEventListener("change", e => sendCommand("/api/volume", { volume: parseInt(e.target.value, 10) }));
document.querySelectorAll(".vol-quick").forEach(btn => {
    btn.addEventListener("click", () => {
        const v = parseInt(btn.getAttribute("data-vol"), 10);
        volumeSlider.value = v;
        volumeVal.textContent = v + " %";
        sendCommand("/api/volume", { volume: v });
    });
});

document.querySelectorAll(".method-btn").forEach(btn => {
    btn.addEventListener("click", () => {
        selectedMethod = btn.getAttribute("data-method");
        document.querySelectorAll(".method-btn").forEach(b => b.classList.toggle("active", b === btn));
    });
});

kioskSensSlider.addEventListener("input", e => { kioskSensVal.textContent = e.target.value + "%"; });

saveSettingsBtn.addEventListener("click", async () => {
    const dict = translations[currentLang] || translations.de;
    const payload = {
        dashboardUrl: kioskUrlInput.value.trim(),
        ignoreSslErrors: kioskSslCheckbox.checked,
        pinProtectionEnabled: kioskPinCheckbox.checked,
        kioskEnabled: kioskLockCheckbox.checked,
        screenOffMethod: selectedMethod,
        screenTimeoutMinutes: parseInt(kioskTimeoutInput.value, 10) || 0,
        motionDetectionEnabled: kioskMotionCheckbox.checked,
        motionDetectionSensitivity: parseInt(kioskSensSlider.value, 10) || 50
    };
    const ok = await sendCommand("/api/settings", payload);
    if (ok) {
        showToast(dict.toast_settings_saved, "success");
        fetchStatus();
    }
});

// Logs events
document.querySelectorAll(".lvl-pill").forEach(pill => {
    pill.addEventListener("click", () => {
        activeLogLevel = pill.getAttribute("data-lvl");
        document.querySelectorAll(".lvl-pill").forEach(p => p.classList.toggle("active", p === pill));
        renderLogs();
    });
});
logsSearch.addEventListener("input", renderLogs);
loadLogsBtn.addEventListener("click", loadLogs);
logsAutoRefresh.addEventListener("change", e => {
    if (logsAutoTimer) { clearInterval(logsAutoTimer); logsAutoTimer = null; }
    if (e.target.checked) {
        loadLogs();
        logsAutoTimer = setInterval(loadLogs, 5000);
    }
});
copyLogsBtn.addEventListener("click", async () => {
    if (!latestFullReport) return;
    const dict = translations[currentLang] || translations.de;
    try {
        await navigator.clipboard.writeText(latestFullReport);
        showToast(dict.toast_logs_copied, "success");
    } catch (e) {
        showToast(dict.toast_cmd_error, "error");
    }
});
downloadLogsBtn.addEventListener("click", () => {
    if (!latestFullReport) return;
    const blob = new Blob([latestFullReport], { type: "text/plain;charset=utf-8" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = "smarthome-kiosk-logs.txt";
    document.body.appendChild(a);
    a.click();
    a.remove();
    URL.revokeObjectURL(url);
});
clearLogsBtn.addEventListener("click", async () => {
    const dict = translations[currentLang] || translations.de;
    const ok = await sendCommand("/api/logs/clear");
    if (ok) {
        latestFullReport = "";
        parsedLogEntries = [];
        renderLogs();
        showToast(dict.toast_logs_cleared, "success");
    }
});

// Auth & API
async function performLogin() {
    const pwd = passwordInput.value.trim();
    const dict = translations[currentLang] || translations.de;
    if (!pwd) { loginError.textContent = dict.toast_login_error; return; }
    loginBtn.disabled = true;
    loginError.textContent = "";
    try {
        const res = await fetch("/api/device/info", { headers: { "X-Kiosk-Password": pwd } });
        if (res.ok) {
            apiPassword = pwd;
            localStorage.setItem("kiosk_api_password", pwd);
            const data = await res.json();
            showDashboard(data);
        } else {
            loginError.textContent = dict.toast_login_error;
        }
    } catch (e) {
        loginError.textContent = dict.toast_login_error;
    } finally {
        loginBtn.disabled = false;
    }
}

async function testConnection(pwd) {
    try {
        const res = await fetch("/api/device/info", { headers: { "X-Kiosk-Password": pwd } });
        if (res.ok) {
            showDashboard(await res.json());
        } else {
            localStorage.removeItem("kiosk_api_password");
            showLogin();
        }
    } catch (e) {
        showLogin();
    }
}

function showLogin() {
    stopPolling();
    dashboardPanel.classList.add("hidden");
    mobileNav.classList.add("hidden");
    loginScreen.classList.remove("hidden");
}

function showDashboard(initialData) {
    loginScreen.classList.add("hidden");
    dashboardPanel.classList.remove("hidden");
    mobileNav.classList.remove("hidden");
    populateSettingsForm(initialData);
    updateUI(initialData, 0);
    startPolling();
}

function performLogout() {
    stopPolling();
    if (logsAutoTimer) { clearInterval(logsAutoTimer); logsAutoTimer = null; }
    apiPassword = "";
    localStorage.removeItem("kiosk_api_password");
    passwordInput.value = "";
    showLogin();
}

async function sendCommand(endpoint, body = null) {
    const dict = translations[currentLang] || translations.de;
    try {
        const opts = {
            method: "POST",
            headers: { "X-Kiosk-Password": apiPassword, "Content-Type": "application/json" }
        };
        if (body) opts.body = JSON.stringify(body);
        const res = await fetch(endpoint, opts);
        if (res.ok) {
            if (!endpoint.includes("/settings") && !endpoint.includes("/logs")) {
                showToast(dict.toast_cmd_success, "success");
            }
            setTimeout(fetchStatus, 300);
            return true;
        } else if (res.status === 401) {
            performLogout();
        } else {
            showToast(dict.toast_cmd_error, "error");
        }
    } catch (e) {
        showToast(dict.toast_cmd_error, "error");
    }
    return false;
}

async function fetchStatus() {
    const t0 = performance.now();
    try {
        const res = await fetch("/api/device/info", { headers: { "X-Kiosk-Password": apiPassword } });
        const ms = Math.round(performance.now() - t0);
        if (res.ok) {
            const data = await res.json();
            updateUI(data, ms);
        } else if (res.status === 401) {
            performLogout();
        }
    } catch (e) {
        connBadge.className = "status-pill status-red";
        connText.textContent = (translations[currentLang] || translations.de).status_offline;
    }
}

function populateSettingsForm(data) {
    if (!data) return;
    if (typeof data.dashboardUrl !== "undefined") kioskUrlInput.value = data.dashboardUrl;
    if (typeof data.ignoreSslErrors !== "undefined") kioskSslCheckbox.checked = !!data.ignoreSslErrors;
    if (typeof data.pinProtectionEnabled !== "undefined") kioskPinCheckbox.checked = !!data.pinProtectionEnabled;
    if (typeof data.kioskEnabled !== "undefined") kioskLockCheckbox.checked = !!data.kioskEnabled;
    if (typeof data.screenTimeoutMinutes !== "undefined") kioskTimeoutInput.value = data.screenTimeoutMinutes;
    if (data.screenOffMethod) {
        selectedMethod = data.screenOffMethod;
        document.querySelectorAll(".method-btn").forEach(b => b.classList.toggle("active", b.getAttribute("data-method") === selectedMethod));
    }
    if (typeof data.motionDetectionEnabled !== "undefined") kioskMotionCheckbox.checked = !!data.motionDetectionEnabled;
    if (typeof data.motionDetectionSensitivity !== "undefined") {
        kioskSensSlider.value = data.motionDetectionSensitivity;
        kioskSensVal.textContent = data.motionDetectionSensitivity + "%";
    }
}

function updateUI(data, latencyMs) {
    const isDe = currentLang === "de";
    connBadge.className = "status-pill status-green";
    connText.textContent = (translations[currentLang] || translations.de).status_connected;
    if (latencyMs > 0) {
        latencyVal.textContent = latencyMs + " ms";
        statLatencyKpi.textContent = latencyMs + " ms";
    }

    if (data.model) {
        sidebarModel.textContent = data.model;
        hdrModelBadge.textContent = data.model;
    }
    if (data.appVersion) {
        sbVersion.textContent = "v" + data.appVersion;
        statVersion.textContent = "v" + data.appVersion;
    }
    if (data.androidVersion) {
        sbAndroid.textContent = data.androidVersion + (data.androidApi ? " (API " + data.androidApi + ")" : "");
        topbarDeviceInfo.textContent = `${data.model || "Tablet"} · Android ${data.androidVersion} · v${data.appVersion || "?"}`;
    }

    // Screen
    const screenOn = typeof data.isScreenOn !== "undefined" ? data.isScreenOn : !data.screenOff;
    if (screenOn) {
        statScreenPill.textContent = isDe ? "Aktiv" : "Active";
        statScreenPill.className = "mini-pill pill-green";
        statScreen.textContent = isDe ? "Eingeschaltet" : "Screen On";
    } else {
        statScreenPill.textContent = "Standby";
        statScreenPill.className = "mini-pill pill-orange";
        statScreen.textContent = isDe ? "Ausgeschaltet" : "Standby";
    }
    const methodMap = { fake: isDe ? "Schwarzbild" : "Black Screen", system: "System", admin: "Admin" };
    statScreenMethod.textContent = methodMap[data.screenOffMethod] || data.screenOffMethod || "Fake";

    // Battery
    if (typeof data.batteryLevel !== "undefined" && data.batteryLevel >= 0) {
        statBattery.textContent = data.batteryLevel + " %";
        batteryBar.style.width = data.batteryLevel + "%";
        batteryBar.className = "progress-fill " + (data.batteryLevel <= 20 ? "fill-red" : data.batteryLevel <= 45 ? "fill-orange" : "fill-green");
    }
    chargingBadge.classList.toggle("hidden", !data.isCharging);

    // RAM
    if (typeof data.freeMemoryMb !== "undefined") {
        const freeMb = data.freeMemoryMb;
        const totalMb = data.totalMemoryMb || 0;
        if (totalMb > 0) {
            const usedPct = Math.round(((totalMb - freeMb) / totalMb) * 100);
            statRam.textContent = freeMb + " / " + totalMb + " MB";
            statRamPct.textContent = usedPct + "% " + (isDe ? "belegt" : "used");
            ramBar.style.width = usedPct + "%";
        } else {
            statRam.textContent = freeMb + " MB";
        }
    }

    // Volume
    if (typeof data.volumePercent !== "undefined" && document.activeElement !== volumeSlider) {
        volumeSlider.value = data.volumePercent;
        volumeVal.textContent = data.volumePercent + " %";
    }

    statMdns.textContent = data.mdnsEnabled ? "mDNS: smarthome-kiosk.local" : "mDNS: off";

    // Services summary
    tblUrl.textContent = data.dashboardUrl || "—";
    tblKiosk.textContent = (data.kioskEnabled ? (isDe ? "Aktiv" : "Active") : (isDe ? "Aus" : "Off")) +
        " · PIN " + (data.pinProtectionEnabled ? (isDe ? "ein" : "on") : (isDe ? "aus" : "off"));
    tblMotion.textContent = (data.motionDetectionEnabled ? (isDe ? "Aktiv" : "Active") : (isDe ? "Aus" : "Off")) +
        ` · ${data.motionDetectionSensitivity || 50}% · Timeout ${data.screenTimeoutMinutes || 0}m`;
}

async function loadLogs() {
    const dict = translations[currentLang] || translations.de;
    try {
        const res = await fetch("/api/logs", { headers: { "X-Kiosk-Password": apiPassword } });
        if (res.ok) {
            const data = await res.json();
            latestFullReport = data.fullReport || "";
            parseLogEntries(data);
            renderLogs();
        } else if (res.status === 401) {
            performLogout();
        } else {
            logsViewer.textContent = dict.toast_cmd_error;
        }
    } catch (e) {
        logsViewer.textContent = dict.toast_cmd_error;
    }
}

function parseLogEntries(data) {
    const entries = [];
    const rawExits = (data.exitReasons || "").split(/\n+/);
    rawExits.forEach(line => {
        const trimmed = line.trim();
        if (!trimmed) return;
        const m = trimmed.match(/^\[([^\]]+)\]\s*(.*)$/);
        entries.push({
            lvl: "EXIT",
            ts: m ? m[1] : "",
            tag: "SystemExit",
            msg: m ? m[2] : trimmed
        });
    });

    const rawApp = (data.appLogs || "").split(/\r?\n/);
    rawApp.forEach(line => {
        if (!line.trim()) return;
        const m = line.match(/^(\d{4}-\d{2}-\d{2}\s+\d{2}:\d{2}:\d{2}\.\d{3})\s+\[([IWE])\/([^\]]+)\]\s*(.*)$/);
        if (m) {
            const lvl = m[2] === "E" ? "ERROR" : m[2] === "W" ? "WARN" : "INFO";
            entries.push({ lvl, ts: m[1], tag: m[3], msg: m[4] });
        } else {
            entries.push({ lvl: "INFO", ts: "", tag: "Trace", msg: line });
        }
    });
    parsedLogEntries = entries;
}

function renderLogs() {
    const q = (logsSearch.value || "").trim().toLowerCase();
    const filtered = parsedLogEntries.filter(item => {
        if (activeLogLevel !== "ALL" && item.lvl !== activeLogLevel) return false;
        if (q && !(item.tag + " " + item.msg + " " + item.ts).toLowerCase().includes(q)) return false;
        return true;
    });
    if (filtered.length === 0) {
        logsViewer.innerHTML = `<div style="color:#64748B;padding:16px;text-align:center;">Keine passenden Log-Einträge.</div>`;
        return;
    }
    logsViewer.innerHTML = filtered.map(item => `
        <div class="log-line">
            ${item.ts ? `<span class="log-ts">${escapeHtml(item.ts)}</span>` : ""}
            <span class="log-lvl lvl-${item.lvl}">${item.lvl}</span>
            <span class="log-tag">[${escapeHtml(item.tag)}]</span>
            <span class="log-msg">${escapeHtml(item.msg)}</span>
        </div>
    `).join("");
}

function escapeHtml(str) {
    return str.replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
}

function startPolling() {
    stopPolling();
    fetchStatus();
    pollingTimer = setInterval(fetchStatus, 3000);
}

function stopPolling() {
    if (pollingTimer) { clearInterval(pollingTimer); pollingTimer = null; }
}

function showToast(msg, type = "info") {
    toast.textContent = msg;
    toast.className = "toast " + type;
    toast.classList.remove("hidden");
    clearTimeout(window._toastTimer);
    window._toastTimer = setTimeout(() => toast.classList.add("hidden"), 2800);
}
