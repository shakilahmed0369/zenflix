document.addEventListener("DOMContentLoaded", function () {
  var menuToggle = document.querySelector(".menu-toggle");
  var mobileDrawer = document.getElementById("mobile-drawer");

  if (menuToggle && mobileDrawer) {
    menuToggle.addEventListener("click", function () {
      var expanded = menuToggle.getAttribute("aria-expanded") === "true";
      menuToggle.setAttribute("aria-expanded", String(!expanded));
      mobileDrawer.hidden = expanded;
    });

    mobileDrawer.querySelectorAll("a").forEach(function (link) {
      link.addEventListener("click", function () {
        menuToggle.setAttribute("aria-expanded", "false");
        mobileDrawer.hidden = true;
      });
    });
  }

  // Horizontal rail scroll controls
  var screenRail = document.getElementById("screen-rail");
  document.querySelectorAll(".rail-btn").forEach(function (button) {
    button.addEventListener("click", function () {
      if (!screenRail) return;
      var direction = Number(button.getAttribute("data-rail-dir") || "1");
      screenRail.scrollBy({
        left: direction * 460,
        behavior: "smooth"
      });
    });
  });

  // Player & Quality preview tabs
  var previewImg = document.getElementById("player-preview-img");
  var playerImages = {
    controls: {
      src: "assets/screen-player.webp",
      alt: "Zenflix landscape video player with subtitle, quality, and gesture seek controls"
    },
    quality: {
      src: "assets/screen-quality.webp",
      alt: "Zenflix manual resolution selector showing 1080p and 720p stream options"
    }
  };

  document.querySelectorAll("[data-player-tab]").forEach(function (tab) {
    tab.addEventListener("click", function () {
      var key = tab.getAttribute("data-player-tab");
      var asset = playerImages[key];
      if (!asset || !previewImg) return;

      document.querySelectorAll("[data-player-tab]").forEach(function (btn) {
        btn.classList.remove("is-active");
        btn.setAttribute("aria-selected", "false");
      });

      tab.classList.add("is-active");
      tab.setAttribute("aria-selected", "true");
      previewImg.src = asset.src;
      previewImg.alt = asset.alt;
    });
  });

  // FAQ accordion toggles
  document.querySelectorAll(".faq-trigger").forEach(function (trigger) {
    trigger.addEventListener("click", function () {
      var item = trigger.closest(".faq-item");
      var panel = item ? item.querySelector(".faq-panel") : null;
      if (!panel) return;

      var isOpen = trigger.getAttribute("aria-expanded") === "true";
      trigger.setAttribute("aria-expanded", String(!isOpen));
      panel.hidden = isOpen;
    });
  });
});
