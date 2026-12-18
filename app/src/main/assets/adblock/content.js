"use strict";

/*
 * Skink ad blocker: content script (top frame only).
 *  - hides ad containers (cosmetic filtering)
 *  - reports the number of blocked requests to the app (shown next to the address bar)
 */
(async () => {
  const host = location.hostname;
  if (!host) return;

  let info;
  try {
    info = await browser.runtime.sendMessage({ type: "page", host: host });
  } catch (e) {
    return;
  }
  if (!info) return;

  if (info.active && info.selectors && info.selectors.length) {
    const style = document.createElement("style");
    style.textContent = info.selectors.join(",\n") + " { display: none !important; }";
    (document.head || document.documentElement).appendChild(style);
  }

  let last = -1;
  async function report() {
    try {
      const r = await browser.runtime.sendMessage({ type: "count" });
      const count = r ? r.count : 0;
      if (count !== last) {
        last = count;
        browser.runtime.sendNativeMessage("browser", { type: "count", count: count });
      }
    } catch (e) {
      // extension is restarting: try again on the next tick
    }
  }

  // Requests keep getting blocked while the page loads: report a few times, then stop.
  [200, 800, 1500, 3000, 6000, 12000, 25000].forEach(ms => setTimeout(report, ms));
  window.addEventListener("load", report);
})();
