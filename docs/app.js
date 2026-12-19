(function () {
  "use strict";

  const RELEASE_FILE = "LetsCode-v4.4.1.apk";
  const RELEASE_FILE_ARM32 = "LetsCode-v4.4.1-arm32.apk";

  // Sticky header gets a subtle border and shadow once the page scrolls.
  const header = document.querySelector(".site-header, .store-header");
  const onScroll = () => {
    if (header) header.classList.toggle("scrolled", window.scrollY > 12);
  };
  window.addEventListener("scroll", onScroll, { passive: true });
  onScroll();

  // Reveal-on-scroll. If IntersectionObserver is unavailable, show everything.
  const revealItems = Array.from(document.querySelectorAll(".reveal"));
  if (!("IntersectionObserver" in window)) {
    revealItems.forEach((el) => el.classList.add("in"));
  } else {
    const observer = new IntersectionObserver(
      (entries) => {
        entries.forEach((entry) => {
          if (entry.isIntersecting) {
            entry.target.classList.add("in");
            observer.unobserve(entry.target);
          }
        });
      },
      { rootMargin: "0px 0px -8% 0px", threshold: 0.08 }
    );
    revealItems.forEach((el) => observer.observe(el));
  }

  // Screenshot rail arrows: scroll one card at a time and reflect disabled state.
  const rail = document.getElementById("shotRail");
  const railButtons = Array.from(document.querySelectorAll("[data-rail]"));
  if (rail && railButtons.length) {
    const updateRailButtons = () => {
      const max = rail.scrollWidth - rail.clientWidth - 2;
      railButtons.forEach((button) => {
        const dir = button.getAttribute("data-rail") === "next" ? 1 : -1;
        button.disabled = dir > 0 ? rail.scrollLeft >= max : rail.scrollLeft <= 2;
      });
    };
    railButtons.forEach((button) => {
      button.addEventListener("click", () => {
        const dir = button.getAttribute("data-rail") === "next" ? 1 : -1;
        const card = rail.querySelector(".shot-card");
        const step = card ? card.getBoundingClientRect().width + 18 : 240;
        rail.scrollBy({ left: dir * step, behavior: "smooth" });
      });
    });
    rail.addEventListener("scroll", updateRailButtons, { passive: true });
    window.addEventListener("resize", updateRailButtons);
    updateRailButtons();
  }

  // Small, non-blocking toast for copy/download feedback.
  let toastTimer = null;
  function showToast(message) {
    let toast = document.getElementById("lc-toast");
    if (!toast) {
      toast = document.createElement("div");
      toast.id = "lc-toast";
      toast.setAttribute("role", "status");
      toast.setAttribute("aria-live", "polite");
      Object.assign(toast.style, {
        position: "fixed",
        left: "50%",
        bottom: "26px",
        transform: "translate(-50%, 16px)",
        maxWidth: "calc(100vw - 32px)",
        padding: "11px 17px",
        borderRadius: "18px",
        background: "#c9f73a",
        color: "#101600",
        font: "600 13px/1.4 'Space Grotesk', system-ui, sans-serif",
        boxShadow: "0 16px 42px rgba(0,0,0,.5)",
        opacity: "0",
        pointerEvents: "none",
        transition: "opacity .2s ease, transform .2s ease",
        zIndex: "999",
        textAlign: "center",
      });
      document.body.appendChild(toast);
    }
    toast.textContent = message;
    requestAnimationFrame(() => {
      toast.style.opacity = "1";
      toast.style.transform = "translate(-50%, 0)";
    });
    window.clearTimeout(toastTimer);
    toastTimer = window.setTimeout(() => {
      toast.style.opacity = "0";
      toast.style.transform = "translate(-50%, 16px)";
    }, 2600);
  }

  // Copy buttons (the checksum and code samples).
  async function copyText(text) {
    if (navigator.clipboard && window.isSecureContext) {
      await navigator.clipboard.writeText(text);
      return;
    }
    const area = document.createElement("textarea");
    area.value = text;
    area.setAttribute("readonly", "");
    area.style.position = "fixed";
    area.style.opacity = "0";
    document.body.appendChild(area);
    area.select();
    const ok = document.execCommand("copy");
    document.body.removeChild(area);
    if (!ok) throw new Error("copy failed");
  }

  document.querySelectorAll("[data-copy-text]").forEach((button) => {
    button.addEventListener("click", async () => {
      const text = button.getAttribute("data-copy-text") || "";
      const original = button.textContent;
      try {
        await copyText(text);
        button.textContent = "Copied";
        showToast("Checksum copied to clipboard");
      } catch (_) {
        button.textContent = "Select & copy";
        showToast("Could not access the clipboard - select the text instead");
      }
      window.setTimeout(() => {
        button.textContent = original;
      }, 1700);
    });
  });

  // Download feedback. The anchor itself is never prevented so the browser always starts the download.
  document.querySelectorAll("[data-download]").forEach((link) => {
    link.addEventListener("click", () => {
      const abi = (link.getAttribute("data-download") || "").toLowerCase();
      const href = (link.getAttribute("href") || "").toLowerCase();
      const isArm32 = abi === "armeabi-v7a" || abi === "arm32" || href.includes("arm32") || /32-bit/i.test(link.textContent || "");
      showToast(
        isArm32
          ? "Starting 32-bit ARM download \u00b7 " + RELEASE_FILE_ARM32 + " (12.7 MB)"
          : "Starting download \u00b7 " + RELEASE_FILE + " (18.0 MB)"
      );
    });
  });
})();
