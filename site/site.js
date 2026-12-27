(() => {
  const root = document.documentElement;
  const storageKey = "cutvia-theme";
  const mq = window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)");

  function applyTheme(theme) {
    if (theme === "light" || theme === "dark") {
      root.setAttribute("data-theme", theme);
    } else {
      root.removeAttribute("data-theme");
    }
    const effective = theme || (mq && mq.matches ? "dark" : "light");
    const btn = document.getElementById("theme-toggle");
    if (btn) {
      const isDark = effective === "dark";
      btn.setAttribute("aria-pressed", String(isDark));
      btn.textContent = isDark ? (btn.dataset.light || "Light") : (btn.dataset.dark || "Dark");
    }
  }

  let saved = null;
  try { saved = localStorage.getItem(storageKey); } catch {}
  applyTheme(saved);

  document.addEventListener("DOMContentLoaded", () => {
    applyTheme(saved);
    const btn = document.getElementById("theme-toggle");
    if (btn) {
      btn.addEventListener("click", () => {
        const current = root.getAttribute("data-theme") || (mq && mq.matches ? "dark" : "light");
        const next = current === "dark" ? "light" : "dark";
        saved = next;
        try { localStorage.setItem(storageKey, next); } catch {}
        applyTheme(next);
      });
    }

    for (const copyBtn of document.querySelectorAll("[data-copy]")) {
      copyBtn.addEventListener("click", async () => {
        const value = copyBtn.getAttribute("data-copy");
        if (!value || !navigator.clipboard) return;
        try {
          await navigator.clipboard.writeText(value);
          const orig = copyBtn.textContent;
          copyBtn.textContent = copyBtn.dataset.copied || "Copied";
          setTimeout(() => { copyBtn.textContent = orig; }, 1600);
        } catch {}
      });
    }
  });
})();
