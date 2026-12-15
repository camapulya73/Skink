"use strict";

/*
 * GeckoBrowser blocker: background script.
 *  - loads filter lists and blocks matching requests (webRequest, blocking):
 *      lists/domains.txt          advertising (switched by the ad blocker switch)
 *      lists/trackers.txt         trackers, level Standard (trackerLevel >= 1)
 *      lists/trackers-strict.txt  more trackers, level Strict (trackerLevel >= 2)
 *      + downloaded lists (REMOTE_LISTS), refreshed about once a day
 *  - keeps a per-tab counter of blocked requests, answers the content script
 *  - receives settings and commands from the app, reports the state of the lists back
 *
 * Supported list line formats (mix them freely, so any public list can be dropped in):
 *   example.com                 plain domain
 *   0.0.0.0 example.com         hosts file line
 *   ||example.com^              Adblock-style domain rule
 *   @@||example.com^            exception: never block this domain
 *   ! comment / # comment       ignored
 * Rules with options other than third-party / important are skipped (they are not domain-wide).
 * A domain rule also covers all of its subdomains.
 */

// Public lists downloaded by the "update" command. target: "ads" or "trackers".
const REMOTE_LISTS = [
  { id: "adguard-dns", target: "ads",
    url: "https://adguardteam.github.io/AdGuardSDNSFilter/Filters/filter.txt" },
  { id: "adguard-russian", target: "ads",
    url: "https://filters.adtidy.org/extension/ublock/filters/1.txt" },
  { id: "adguard-tracking", target: "trackers",
    url: "https://filters.adtidy.org/extension/ublock/filters/3.txt" }
];
const DAY_MS = 24 * 60 * 60 * 1000;

// Used only if lists/domains.txt cannot be loaded.
const FALLBACK_DOMAINS = [
  "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adservice.google.com",
  "googletagservices.com", "2mdn.net", "adnxs.com", "taboola.com", "outbrain.com", "criteo.com",
  "amazon-adsystem.com", "an.yandex.ru", "yabs.yandex.ru", "adfox.ru", "adriver.ru"
];

// Containers that are hidden on every page (cosmetic filtering). Kept conservative.
const COSMETIC_SELECTORS = [
  "ins.adsbygoogle",
  ".adsbygoogle",
  "[id^='google_ads_iframe']",
  "[id^='google_ads_']",
  "[id^='div-gpt-ad']",
  "[data-google-query-id]",
  "[data-ad-slot]",
  "iframe[src*='googlesyndication.com']",
  "iframe[src*='doubleclick.net']",
  "[id^='yandex_rtb_']",
  ".advertisement",
  ".ad-banner",
  ".ad-slot"
];

const SAFE_OPTIONS = new Set(["third-party", "3p", "important", "all"]);

const state = {
  adsEnabled: true,
  trackerLevel: 1,
  autoUpdate: true,
  allowlist: new Set(),
  // bundled lists
  ads: new Set(),
  trackers: new Set(),
  trackersStrict: new Set(),
  exceptions: new Set(),
  // downloaded lists
  remoteAds: new Set(),
  remoteTrackers: new Set(),
  remoteExceptions: new Set(),
  updatedAt: 0,
  updating: false,
  lastError: ""
};

const counts = new Map(); // tabId -> number of blocked requests on the current page
let appPort = null;

function hostOf(url) {
  try {
    return new URL(url).hostname.toLowerCase();
  } catch (e) {
    return "";
  }
}

// true if `host` or any parent domain of it is in `set`
function inSet(set, host) {
  let h = host;
  while (h) {
    if (set.has(h)) return true;
    const dot = h.indexOf(".");
    if (dot < 0) break;
    h = h.slice(dot + 1);
  }
  return false;
}

function sameSite(a, b) {
  return a === b || a.endsWith("." + b) || b.endsWith("." + a);
}

function topUrl(details) {
  const fa = details.frameAncestors;
  if (fa && fa.length) return fa[fa.length - 1].url;
  return details.documentUrl || details.originUrl || "";
}

function optionsOk(options) {
  if (!options) return true;
  return options.split(",").every(o => SAFE_OPTIONS.has(o.trim().toLowerCase()));
}

function looksLikeIp(host) {
  return /^[0-9.]+$/.test(host) || host.indexOf(":") >= 0;
}

function parseList(text, target, exceptionsTarget) {
  for (let line of text.split(/\r?\n/)) {
    line = line.trim();
    if (!line || line[0] === "#" || line[0] === "!" || line[0] === "[") continue;
    let m;
    if ((m = /^@@\|\|([a-z0-9.-]+)\^?(?:\$(.*))?$/i.exec(line))) {
      if (optionsOk(m[2])) exceptionsTarget.add(m[1].toLowerCase());
    } else if ((m = /^\|\|([a-z0-9.-]+)\^(?:\$(.*))?$/i.exec(line))) {
      if (optionsOk(m[2])) target.add(m[1].toLowerCase());
    } else if ((m = /^(?:0\.0\.0\.0|127\.0\.0\.1)\s+([a-z0-9._-]+)/i.exec(line))) {
      const host = m[1].toLowerCase();
      if (host !== "localhost" && !looksLikeIp(host)) target.add(host);
    } else if (/^[a-z0-9-]+(\.[a-z0-9-]+)+$/i.test(line) && !looksLikeIp(line)) {
      target.add(line.toLowerCase());
    }
  }
}

async function loadBundled(file, target) {
  try {
    const response = await fetch(browser.runtime.getURL("lists/" + file));
    parseList(await response.text(), target, state.exceptions);
  } catch (e) {
    console.error("blocker: cannot load lists/" + file, e);
  }
}

async function loadLists() {
  await Promise.all([
    loadBundled("domains.txt", state.ads),
    loadBundled("trackers.txt", state.trackers),
    loadBundled("trackers-strict.txt", state.trackersStrict)
  ]);
  if (state.ads.size === 0) FALLBACK_DOMAINS.forEach(d => state.ads.add(d));
  console.log("blocker: loaded " + state.ads.size + " ad, " + state.trackers.size + " tracker, " +
              state.trackersStrict.size + " strict-tracker domains");
}

// ---------- downloaded lists ----------

async function loadRemoteFromStorage() {
  try {
    const stored = await browser.storage.local.get("remote");
    const r = stored && stored.remote;
    if (r) {
      state.remoteAds = new Set(r.ads || []);
      state.remoteTrackers = new Set(r.trackers || []);
      state.remoteExceptions = new Set(r.exceptions || []);
      state.updatedAt = r.updatedAt || 0;
      console.log("blocker: restored downloaded lists (" + state.remoteAds.size + " ads, " +
                  state.remoteTrackers.size + " trackers)");
    }
  } catch (e) {
    console.error("blocker: cannot read stored lists", e);
  }
}

async function fetchText(url) {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), 30000);
  try {
    const response = await fetch(url, { cache: "no-store", signal: ctrl.signal });
    if (!response.ok) throw new Error("HTTP " + response.status);
    return await response.text();
  } finally {
    clearTimeout(timer);
  }
}

async function updateRemoteLists() {
  if (state.updating) return;
  state.updating = true;
  state.lastError = "";
  sendStatus();

  const ads = new Set(), trackers = new Set(), exceptions = new Set();
  let failed = 0;
  for (const list of REMOTE_LISTS) {
    try {
      const text = await fetchText(list.url);
      parseList(text, list.target === "trackers" ? trackers : ads, exceptions);
    } catch (e) {
      failed++;
      state.lastError = list.id + ": " + (e && e.message ? e.message : String(e));
      console.error("blocker: cannot download " + list.id, e);
    }
  }

  // All or nothing: a partial update would silently drop the lists that failed.
  if (failed === 0) {
    state.remoteAds = ads;
    state.remoteTrackers = trackers;
    state.remoteExceptions = exceptions;
    state.updatedAt = Date.now();
    try {
      await browser.storage.local.set({
        remote: {
          ads: Array.from(ads),
          trackers: Array.from(trackers),
          exceptions: Array.from(exceptions),
          updatedAt: state.updatedAt
        }
      });
    } catch (e) {
      console.error("blocker: cannot store the lists", e);
    }
    console.log("blocker: lists updated (" + ads.size + " ads, " + trackers.size + " trackers)");
  }
  state.updating = false;
  sendStatus();
}

function maybeAutoUpdate() {
  if (state.autoUpdate && !state.updating && Date.now() - state.updatedAt > DAY_MS) {
    updateRemoteLists();
  }
}

function sendStatus() {
  if (!appPort) return;
  try {
    appPort.postMessage({
      type: "listsStatus",
      ads: state.remoteAds.size,
      trackers: state.remoteTrackers.size,
      updatedAt: state.updatedAt,
      updating: state.updating,
      error: state.lastError
    });
  } catch (e) {
    // the app is going away
  }
}

// ---------- blocking ----------

// Which list (if any) blocks this host under the current settings
function categoryOf(host) {
  if (state.adsEnabled && (inSet(state.ads, host) || inSet(state.remoteAds, host))) return "ad";
  if (state.trackerLevel >= 1 && (inSet(state.trackers, host) || inSet(state.remoteTrackers, host))) return "tracker";
  if (state.trackerLevel >= 2 && inSet(state.trackersStrict, host)) return "tracker";
  return null;
}

function isException(host) {
  return inSet(state.exceptions, host) || inSet(state.remoteExceptions, host);
}

function isAllowlisted(host) {
  return !!host && inSet(state.allowlist, host);
}

browser.webRequest.onBeforeRequest.addListener(
  details => {
    if (details.type === "main_frame") {
      counts.set(details.tabId, 0);
      return {};
    }

    const host = hostOf(details.url);
    if (!host) return {};
    if (!categoryOf(host) || isException(host)) return {};

    const top = hostOf(topUrl(details));
    if (top && (isAllowlisted(top) || sameSite(host, top))) return {};

    counts.set(details.tabId, (counts.get(details.tabId) || 0) + 1);
    return { cancel: true };
  },
  { urls: ["<all_urls>"] },
  ["blocking"]
);

browser.tabs && browser.tabs.onRemoved && browser.tabs.onRemoved.addListener(id => counts.delete(id));

// Content script asks: "should I hide ads here, and how many requests were blocked on this tab?"
browser.runtime.onMessage.addListener((message, sender) => {
  if (!message) return;
  const tabId = sender && sender.tab ? sender.tab.id : -1;
  if (message.type === "page") {
    const active = state.adsEnabled && !isAllowlisted((message.host || "").toLowerCase());
    return Promise.resolve({
      active: active,
      selectors: active ? COSMETIC_SELECTORS : [],
      count: counts.get(tabId) || 0
    });
  }
  if (message.type === "count") {
    return Promise.resolve({ count: counts.get(tabId) || 0 });
  }
});

// ---------- the app ----------

function connectToApp() {
  const port = browser.runtime.connectNative("browser");
  appPort = port;
  port.onMessage.addListener(message => {
    if (!message) return;
    if (message.type === "config") {
      state.adsEnabled = message.enabled !== false;
      state.trackerLevel = Number(message.trackerLevel) || 0;
      state.autoUpdate = message.autoUpdate !== false;
      state.allowlist = new Set((message.allowlist || []).map(s => String(s).toLowerCase()));
      sendStatus();
      maybeAutoUpdate();
    } else if (message.type === "updateLists") {
      updateRemoteLists();
    }
  });
  port.onDisconnect.addListener(() => {
    appPort = null;
    console.log("blocker: app port closed");
  });
}

loadLists().then(loadRemoteFromStorage).then(sendStatus);
connectToApp();
