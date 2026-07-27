(function () {
  "use strict";

  var reduceMotion = window.matchMedia("(prefers-reduced-motion: reduce)").matches;

  /* Sticky header state */
  var header = document.querySelector("[data-site-header]");
  if (header) {
    var onScroll = function () {
      header.classList.toggle("is-scrolled", window.scrollY > 8);
    };
    onScroll();
    window.addEventListener("scroll", onScroll, { passive: true });
  }

  /* Mobile navigation */
  var toggle = document.querySelector("[data-nav-toggle]");
  var nav = document.querySelector("[data-site-nav]");
  var backdrop = document.querySelector("[data-nav-backdrop]");

  function setNavOpen(open) {
    if (!toggle || !nav) return;
    toggle.setAttribute("aria-expanded", open ? "true" : "false");
    nav.classList.toggle("is-open", open);
    document.body.classList.toggle("nav-open", open);
    if (backdrop) {
      if (open) backdrop.removeAttribute("hidden");
      else backdrop.setAttribute("hidden", "");
    }
  }

  if (toggle && nav) {
    toggle.addEventListener("click", function () {
      var open = toggle.getAttribute("aria-expanded") !== "true";
      setNavOpen(open);
    });

    nav.querySelectorAll("a").forEach(function (link) {
      link.addEventListener("click", function () {
        setNavOpen(false);
      });
    });

    if (backdrop) {
      backdrop.addEventListener("click", function () {
        setNavOpen(false);
      });
    }

    document.addEventListener("keydown", function (event) {
      if (event.key === "Escape") setNavOpen(false);
    });

    window.addEventListener("resize", function () {
      if (window.matchMedia("(min-width: 901px)").matches) setNavOpen(false);
    });
  }

  /* Active section highlighting */
  var sectionIds = ["features", "how-it-works", "install", "roadmap", "faq", "demo", "trust", "alpha"];
  var navLinks = Array.prototype.slice.call(document.querySelectorAll(".site-nav a[href*='#']"));

  function setCurrent(id) {
    navLinks.forEach(function (link) {
      var href = link.getAttribute("href") || "";
      var match = href.indexOf("#" + id) !== -1;
      if (match) link.setAttribute("aria-current", "true");
      else link.removeAttribute("aria-current");
    });
  }

  if ("IntersectionObserver" in window && navLinks.length) {
    var observed = sectionIds
      .map(function (id) { return document.getElementById(id); })
      .filter(Boolean);

    var ioNav = new IntersectionObserver(
      function (entries) {
        entries.forEach(function (entry) {
          if (entry.isIntersecting) setCurrent(entry.target.id);
        });
      },
      { rootMargin: "-40% 0px -50% 0px", threshold: 0.01 }
    );
    observed.forEach(function (el) { ioNav.observe(el); });
  }

  /* Reveal on scroll */
  var reveals = document.querySelectorAll(".reveal");
  if (reduceMotion) {
    reveals.forEach(function (el) { el.classList.add("is-visible"); });
  } else if ("IntersectionObserver" in window) {
    var ioReveal = new IntersectionObserver(
      function (entries) {
        entries.forEach(function (entry) {
          if (entry.isIntersecting) {
            entry.target.classList.add("is-visible");
            ioReveal.unobserve(entry.target);
          }
        });
      },
      { threshold: 0.12, rootMargin: "0px 0px -6% 0px" }
    );
    reveals.forEach(function (el) { ioReveal.observe(el); });
  } else {
    reveals.forEach(function (el) { el.classList.add("is-visible"); });
  }

  /* Product walkthrough tabs */
  var demo = document.querySelector("[data-demo]");
  if (demo) {
    var tabs = Array.prototype.slice.call(demo.querySelectorAll("[role='tab']"));
    var panels = Array.prototype.slice.call(demo.querySelectorAll("[role='tabpanel']"));

    function activate(index, focusTab) {
      tabs.forEach(function (tab, i) {
        var selected = i === index;
        tab.setAttribute("aria-selected", selected ? "true" : "false");
        tab.setAttribute("tabindex", selected ? "0" : "-1");
        if (panels[i]) {
          panels[i].classList.toggle("is-active", selected);
          if (selected) panels[i].removeAttribute("hidden");
          else panels[i].setAttribute("hidden", "");
        }
      });
      if (focusTab && tabs[index]) tabs[index].focus();
    }

    tabs.forEach(function (tab, index) {
      tab.addEventListener("click", function () { activate(index, false); });
      tab.addEventListener("keydown", function (event) {
        var next = index;
        if (event.key === "ArrowDown" || event.key === "ArrowRight") next = (index + 1) % tabs.length;
        else if (event.key === "ArrowUp" || event.key === "ArrowLeft") next = (index - 1 + tabs.length) % tabs.length;
        else if (event.key === "Home") next = 0;
        else if (event.key === "End") next = tabs.length - 1;
        else return;
        event.preventDefault();
        activate(next, true);
      });
    });
  }

  /* Download CTA: try latest release API, fall back to releases page */
  var releaseFallback = "https://github.com/warrent9030-maker/ForgeAndFable/releases/latest";
  var downloadLinks = document.querySelectorAll("[data-download-cta]");

  function setDownloadHref(url) {
    downloadLinks.forEach(function (link) {
      link.setAttribute("href", url);
    });
  }

  if (downloadLinks.length && window.fetch) {
    fetch("https://api.github.com/repos/warrent9030-maker/ForgeAndFable/releases/latest", {
      headers: { Accept: "application/vnd.github+json" }
    })
      .then(function (response) {
        if (!response.ok) throw new Error("release lookup failed");
        return response.json();
      })
      .then(function (data) {
        var asset = (data.assets || []).find(function (item) {
          return /\.apk$/i.test(item.name || "");
        });
        if (asset && asset.browser_download_url) {
          setDownloadHref(asset.browser_download_url);
          var meta = document.querySelector("[data-release-meta]");
          if (meta && data.tag_name) {
            meta.textContent = data.tag_name;
          }
        } else if (data.html_url) {
          setDownloadHref(data.html_url);
        }
      })
      .catch(function () {
        setDownloadHref(releaseFallback);
      });
  }
})();
