(() => {
  "use strict";

  const root = document.body.dataset.root || "";
  const lang = document.documentElement.lang || "ru";
  const isRu = lang.toLowerCase().startsWith("ru");
  const kb = isRu ? "КБ" : "KB";
  const mb = isRu ? "МБ" : "MB";

  function formatSize(bytes) {
    if (!Number.isFinite(bytes) || bytes <= 0) return "";
    if (bytes < 1024 * 1024) return Math.round(bytes / 1024) + " " + kb;
    const value = (bytes / (1024 * 1024)).toFixed(1);
    return (isRu ? value.replace(".", ",") : value) + " " + mb;
  }

  function setAll(selector, value) {
    document.querySelectorAll(selector).forEach((element) => {
      element.textContent = value;
    });
  }

  // Static values in HTML are the no-JS fallback; this refresh keeps them in
  // sync with releases.json after `sync-release.ps1`.
  fetch(root + "releases.json", { cache: "no-store" })
    .then((response) => (response.ok ? response.json() : Promise.reject(new Error("no release manifest"))))
    .then((data) => {
      const android = data && data.android;
      if (!android) return;

      setAll("[data-release-version]", android.version);
      if (android.size) setAll("[data-release-size]", formatSize(android.size));
      if (android.sha256) {
        setAll("[data-release-sha]", android.sha256);
        document.querySelectorAll("[data-copy]").forEach((button) => {
          button.dataset.copy = android.sha256;
        });
      }
      document.querySelectorAll("[data-release-file]").forEach((link) => {
        link.href = root + android.file;
      });
    })
    .catch(() => {
      /* The HTML fallback is already correct for the committed build. */
    });

  document.querySelectorAll("[data-copy]").forEach((button) => {
    button.addEventListener("click", async () => {
      const value = button.dataset.copy;
      if (!value) return;

      try {
        await navigator.clipboard.writeText(value);
      } catch (error) {
        const area = document.createElement("textarea");
        area.value = value;
        area.setAttribute("readonly", "");
        area.style.position = "fixed";
        area.style.opacity = "0";
        document.body.appendChild(area);
        area.select();
        document.execCommand("copy");
        area.remove();
      }

      const original = button.textContent;
      button.textContent = button.dataset.copied || "Copied";
      window.setTimeout(() => {
        button.textContent = original;
      }, 1600);
    });
  });

  document.querySelectorAll("[data-year]").forEach((element) => {
    element.textContent = String(new Date().getFullYear());
  });
})();
