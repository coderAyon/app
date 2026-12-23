(() => {
  const APK_URL = "https://github.com/coderAyon/app/releases/download/latest/ShieldGuard-latest.apk";
  const REPO_URL = "https://github.com/coderAyon/app";

  const STEPS = [
    {
      id: 1,
      img: "assets/screenshots/step1-mode.png",
      en: {
        tag: "Step 1 of 6 · Install & Open",
        title: "Download APK & Choose Remote Control",
        bullets: [
          "Download ShieldGuard-latest.apk and allow Chrome / Files to install unknown apps if prompted.",
          "Open ShieldGuard on the child's phone.",
          "Tap \"For remote control\" to pair with Parent Console."
        ],
        tip: "If Chrome asks 'File might be harmful', tap 'Download anyway' — this is standard for direct APK installs outside Play Store."
      },
      bn: {
        tag: "ধাপ ১ / ৬ · APK ইনস্টল ও ওপেন",
        title: "APK ডাউনলোড করে Remote Control সিলেক্ট করুন",
        bullets: [
          "উপরের Download APK বাটনে ট্যাপ করে ShieldGuard-latest.apk ডাউনলোড ও ইনস্টল করুন ('Allow from this source' অন করে দিন)।",
          "বাচ্চার ফোনে ShieldGuard ওপেন করুন।",
          "\"For remote control\" অপশনে ট্যাপ করুন।"
        ],
        tip: "Chrome-এ 'File might be harmful' দেখালে 'Download anyway' চাপুন — Play Store-এর বাইরের সব APK-তে এটা স্বাভাবিক।"
      }
    },
    {
      id: 2,
      img: "assets/screenshots/step2-parent-invite.png",
      en: {
        tag: "Step 2 of 6 · Parent Invite",
        title: "Generate Invite Link or QR on Parent Phone",
        bullets: [
          "Sign in to ShieldGuard Parent Mode on your own phone and tap Pair Child Device.",
          "Use \"Share Invite URL\" / \"Copy URL\" to send the invite link via WhatsApp or Messenger.",
          "Or keep the 6-digit code & QR visible to scan directly."
        ],
        tip: "Clicking the shared Invite URL automatically opens this page with the child's 6-digit pairing code preloaded."
      },
      bn: {
        tag: "ধাপ ২ / ৬ · প্যারেন্ট ইনভাইট",
        title: "Parent ফোন থেকে Invite Link বা QR তৈরি করুন",
        bullets: [
          "নিজের ফোনে ShieldGuard Parent Mode লগইন করে Pair Child Device খুলুন।",
          "\"Share Invite URL\" বা \"Copy URL\" দিয়ে বাচ্চার ফোনে লিংক পাঠান।",
          "চাইলে সরাসরি QR কোড বা ৬ সংখ্যার কোড স্ক্যানের জন্য প্রস্তুত রাখুন।"
        ],
        tip: "ইনভাইট লিংকে ক্লিক করলে এই পেজেই কোডসহ চলে আসবে — আলাদা কোড মুখস্থ করতে হবে না।"
      }
    },
    {
      id: 3,
      img: "assets/screenshots/step3-child-role.png",
      en: {
        tag: "Step 3 of 6 · Select Role",
        title: "Pick Child Mode",
        bullets: [
          "On the role selector screen, tap \"Child Mode\" (Pair with parent & activate protection).",
          "Do not select Parent Mode on the child's phone."
        ],
        tip: "If the child opened ShieldGuard from this page's \"Open in ShieldGuard App\" button, it jumps straight to pairing."
      },
      bn: {
        tag: "ধাপ ৩ / ৬ · Child Mode নির্বাচন",
        title: "বাচ্চার ফোনে Child Mode সিলেক্ট করুন",
        bullets: [
          "Role selection স্ক্রিনে \"Child Mode\" কার্ডে ট্যাপ করুন।",
          "বাচ্চার ফোনে ভুলেও Parent Mode সিলেক্ট করবেন না।"
        ],
        tip: "এই পেজের \"Open in ShieldGuard App\" বাটনে ট্যাপ করলে সরাসরি Child Pairing-এ চলে যাবে।"
      }
    },
    {
      id: 4,
      img: "assets/screenshots/step4-child-pair.png",
      en: {
        tag: "Step 4 of 6 · Bind Device",
        title: "Scan QR, Paste Invite URL, or Enter 6-Digit Code",
        bullets: [
          "Option A: Tap \"Open in ShieldGuard App\" from this invite page to auto-fill the Invite URL.",
          "Option B: Paste the Invite URL, scan the Parent QR code, or type the 6-digit code.",
          "Tap \"Bind Device via Invite URL\" (or \"Bind Child Device with Code\")."
        ],
        tip: "Wait 2–3 seconds until binding succeeds and advances automatically to permissions."
      },
      bn: {
        tag: "ধাপ ৪ / ৬ · ডিভাইস পেয়ারিং",
        title: "QR স্ক্যান, Invite URL পেস্ট, বা ৬ সংখ্যার কোড দিন",
        bullets: [
          "সবচেয়ে সহজ: APK ইনস্টল পর এই পেজের \"Open in ShieldGuard App\" চাপলেই Invite URL অটো বসে যাবে।",
          "অথবা QR স্ক্যান করুন বা ৬ সংখ্যার কোড লিখে দিন।",
          "নিচের \"Bind Device\" বাটনে ট্যাপ করুন।"
        ],
        tip: "কয়েক সেকেন্ডের মধ্যে ডিভাইস লিংক হয়ে Step 2 (Permissions)-এ চলে যাবে।"
      }
    },
    {
      id: 5,
      img: "assets/screenshots/step5-child-permissions.png",
      en: {
        tag: "Step 5 of 6 · Permissions",
        title: "Enable Required Protection Permissions",
        bullets: [
          "Turn on Accessibility Service (needed for Reels count, Study Mode & anti-uninstall lock).",
          "Allow Usage Access, Display over other apps, and Activate Device Admin.",
          "Optionally enable DNS Shield VPN for Bangla/English Safe Browsing & Internet Cut."
        ],
        tip: "Android 13/14+ Restricted Settings: If ShieldGuard Accessibility toggle is greyed out, open Phone Settings -> Apps -> ShieldGuard -> ⋮ (top-right) -> \"Allow restricted settings\", then return and turn it ON."
      },
      bn: {
        tag: "ধাপ ৫ / ৬ · জরুরি পারমিশন",
        title: "সুরক্ষার জন্য প্রয়োজনীয় পারমিশন অন করুন",
        bullets: [
          "Accessibility Service অন করুন (Reels count, Study Mode ও Uninstall Lock-এর জন্য)।",
          "Usage Access, Display over other apps এবং Device Admin চালু করুন।",
          "Safe Browsing ও Selective Internet Cut চাইলে DNS Shield VPN অ্যালাউ করুন।"
        ],
        tip: "Android 13+ ফোনে Accessibility অন না হলে: Settings -> Apps -> ShieldGuard -> উপরের ⋮ মেনু -> \"Allow restricted settings\" অন করে ফিরে এসে Accessibility চালু করুন।"
      }
    },
    {
      id: 6,
      img: "assets/screenshots/step6-child-protected.png",
      en: {
        tag: "Step 6 of 6 · Protection Active",
        title: "Verify \"Child Device Protected\" & Manage Remotely",
        bullets: [
          "Tap Activate Child Protection once permissions are green.",
          "When \"Child Device Protected\" appears, setup is 100% done.",
          "Control Daily Reels, Long Videos, YouTube Study Mode & Screen Locks anytime from Parent Console."
        ],
        tip: "You can also enable Stealth Calculator mode later from Parent Controls so the child cannot easily find or tamper with the icon."
      },
      bn: {
        tag: "ধাপ ৬ / ৬ · প্রোটেকশন চালু",
        title: "\"Child Device Protected\" নিশ্চিত করুন",
        bullets: [
          "সব required permission সবুজ হলে Activate Child Protection চাপুন।",
          "\"Child Device Protected\" দেখালে কানেকশন সম্পূর্ণ।",
          "এখন Parent Console থেকেই Reels Limit, Long Video Limit, YouTube Study Mode এবং App Lock কন্ট্রোল করতে পারবেন।"
        ],
        tip: "বাচ্চা যেন অ্যাপ খুঁজে uninstall বা বন্ধ না করতে পারে সেজন্য Parent Controls থেকে Stealth Calculator ও Uninstall PIN অন রাখতে পারেন।"
      }
    }
  ];

  let currentLang = localStorage.getItem("sg_lang") === "bn" ? "bn" : "en";
  let activeStepIndex = 0;

  const basePath = document.body.dataset.assetBase || ".";
  const resolveAsset = (rel) => `${basePath}/${rel}`;

  function parseInviteParams() {
    const params = new URLSearchParams(window.location.search);
    const rawCode = (params.get("code") || "").replace(/\D/g, "").slice(0, 6);
    const pid = (params.get("pid") || "").trim();
    return {
      code: rawCode.length === 6 ? rawCode : "",
      pid
    };
  }

  let activeInviteUrl = "";

  function tryCopyToClipboardSilently(text) {
    if (!text) return;
    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).catch(() => fallbackCopy(text));
    } else {
      fallbackCopy(text);
    }
  }

  function fallbackCopy(text) {
    try {
      const ta = document.createElement("textarea");
      ta.value = text;
      ta.setAttribute("readonly", "");
      ta.style.position = "fixed";
      ta.style.opacity = "0";
      document.body.appendChild(ta);
      ta.select();
      document.execCommand("copy");
      document.body.removeChild(ta);
    } catch (_) {
      // Ignore clipboard failures when browser blocks programmatic copy
    }
  }

  function showInviteStatusNote() {
    const note = document.getElementById("invite-status-note");
    if (!note) return;
    note.textContent = currentLang === "bn"
      ? "✓ ইনভাইট লিংক অটো কপি হয়েছে। APK ইনস্টল পর এই পেজের 'Open in ShieldGuard App' চাপুন অথবা ShieldGuard খুলে For remote control -> Child Mode সিলেক্ট করুন।"
      : "✓ Invite link saved to clipboard. After APK install, tap 'Open in ShieldGuard App' above — or open ShieldGuard -> For remote control -> Child Mode.";
    note.classList.add("visible");
  }

  function setupInviteBanner() {
    const { code, pid } = parseInviteParams();
    const section = document.getElementById("invite-section");
    const card = document.getElementById("invite-card");
    if (!code || !card || !section) return;

    const deepLink = pid
      ? `guardian://pair?code=${encodeURIComponent(code)}&pid=${encodeURIComponent(pid)}`
      : `guardian://pair?code=${encodeURIComponent(code)}`;
    const fullInviteUrl = window.location.href;
    activeInviteUrl = fullInviteUrl;

    card.classList.add("visible");
    const formattedCode = `${code.slice(0, 3)} ${code.slice(3)}`;
    document.getElementById("invite-code-display").textContent = formattedCode;
    const openBtn = document.getElementById("open-in-app-btn");
    openBtn.setAttribute("href", deepLink);

    document.getElementById("copy-code-btn").addEventListener("click", async () => {
      await copyText(code, "copy-code-btn", currentLang === "bn" ? "কোড কপি হয়েছে!" : "Code Copied!");
    });
    document.getElementById("copy-url-btn").addEventListener("click", async () => {
      await copyText(fullInviteUrl, "copy-url-btn", currentLang === "bn" ? "লিংক কপি হয়েছে!" : "Invite URL Copied!");
    });
  }

  async function copyText(text, btnId, okLabel) {
    const btn = document.getElementById(btnId);
    if (!btn) return;
    const original = btn.textContent;
    try {
      await navigator.clipboard.writeText(text);
      btn.textContent = okLabel;
      setTimeout(() => { btn.textContent = original; }, 1800);
    } catch {
      fallbackCopy(text);
      btn.textContent = okLabel;
      setTimeout(() => { btn.textContent = original; }, 1800);
    }
  }

  function wireDownloadLinks() {
    document.querySelectorAll("[data-apk-download]").forEach((el) => {
      el.setAttribute("href", APK_URL);
      el.addEventListener("click", () => {
        if (activeInviteUrl) {
          tryCopyToClipboardSilently(activeInviteUrl);
          showInviteStatusNote();
        }
      });
    });
    document.querySelectorAll("[data-repo-link]").forEach((el) => {
      el.setAttribute("href", REPO_URL);
    });
  }

  function applyStaticTranslations() {
    document.querySelectorAll("[data-en][data-bn]").forEach((el) => {
      el.textContent = currentLang === "bn" ? el.dataset.bn : el.dataset.en;
    });
    document.querySelectorAll(".lang-btn").forEach((btn) => {
      btn.classList.toggle("active", btn.dataset.lang === currentLang);
    });
  }

  function renderTour() {
    const pillsWrap = document.getElementById("tour-pills");
    const spotlight = document.getElementById("tour-spotlight");
    const grid = document.getElementById("steps-grid");
    if (!pillsWrap || !spotlight || !grid) return;

    pillsWrap.innerHTML = "";
    STEPS.forEach((step, idx) => {
      const btn = document.createElement("button");
      btn.type = "button";
      btn.className = `tour-pill${idx === activeStepIndex ? " active" : ""}`;
      btn.textContent = currentLang === "bn" ? `ধাপ ${step.id}` : `Step ${step.id}`;
      btn.addEventListener("click", () => {
        activeStepIndex = idx;
        renderTour();
      });
      pillsWrap.appendChild(btn);
    });

    const active = STEPS[activeStepIndex];
    const copy = active[currentLang];
    const prevText = currentLang === "bn" ? "← আগের ধাপ" : "← Previous";
    const nextText = currentLang === "bn" ? "পরের ধাপ →" : "Next Step →";
    const zoomText = currentLang === "bn" ? "বড় করে দেখুন" : "Tap to zoom";
    const imgSrc = resolveAsset(active.img);

    spotlight.innerHTML = `
      <div>
        <span class="tour-step-tag">${copy.tag}</span>
        <h3>${copy.title}</h3>
        <ul class="tour-bullets">
          ${copy.bullets.map((b) => `<li>${b}</li>`).join("")}
        </ul>
        <div class="tour-tip">💡 ${copy.tip}</div>
        <div class="tour-nav">
          <button type="button" class="btn btn-ghost btn-sm" id="tour-prev" ${activeStepIndex === 0 ? "disabled" : ""}>${prevText}</button>
          <button type="button" class="btn btn-primary btn-sm" id="tour-next" ${activeStepIndex === STEPS.length - 1 ? "disabled" : ""}>${nextText}</button>
        </div>
      </div>
      <div>
        <div class="phone-frame" data-zoom-src="${imgSrc}" data-zoom-cap="${copy.title}">
          <img src="${imgSrc}" alt="${copy.title}" loading="lazy" />
          <span class="zoom-hint">${zoomText}</span>
        </div>
      </div>
    `;

    spotlight.querySelector("#tour-prev")?.addEventListener("click", () => {
      if (activeStepIndex > 0) {
        activeStepIndex -= 1;
        renderTour();
      }
    });
    spotlight.querySelector("#tour-next")?.addEventListener("click", () => {
      if (activeStepIndex < STEPS.length - 1) {
        activeStepIndex += 1;
        renderTour();
      }
    });

    grid.innerHTML = "";
    STEPS.forEach((step, idx) => {
      const c = step[currentLang];
      const src = resolveAsset(step.img);
      const card = document.createElement("article");
      card.className = "step-card";
      card.innerHTML = `
        <div class="step-thumb" data-zoom-src="${src}" data-zoom-cap="${c.title}">
          <img src="${src}" alt="${c.title}" loading="lazy" />
        </div>
        <span class="tour-step-tag" style="margin-bottom:0;align-self:flex-start;">${c.tag}</span>
        <h4>${c.title}</h4>
        <p>${c.bullets[0]}</p>
      `;
      card.querySelector("h4").addEventListener("click", () => {
        activeStepIndex = idx;
        renderTour();
        spotlight.scrollIntoView({ behavior: "smooth", block: "center" });
      });
      grid.appendChild(card);
    });

    document.querySelectorAll("[data-zoom-src]").forEach((el) => {
      el.addEventListener("click", () => openLightbox(el.dataset.zoomSrc, el.dataset.zoomCap));
    });
  }

  function setupLightbox() {
    const modal = document.getElementById("lightbox");
    if (!modal) return;
    modal.addEventListener("click", () => modal.classList.remove("open"));
    document.addEventListener("keydown", (e) => {
      if (e.key === "Escape") modal.classList.remove("open");
    });
  }

  function openLightbox(src, caption) {
    const modal = document.getElementById("lightbox");
    const img = document.getElementById("lightbox-img");
    const cap = document.getElementById("lightbox-caption");
    if (!modal || !img || !cap) return;
    img.src = src;
    cap.textContent = caption || "";
    modal.classList.add("open");
  }

  function setupLanguageSwitcher() {
    document.querySelectorAll(".lang-btn").forEach((btn) => {
      btn.addEventListener("click", () => {
        currentLang = btn.dataset.lang;
        localStorage.setItem("sg_lang", currentLang);
        applyStaticTranslations();
        renderTour();
      });
    });
  }

  document.addEventListener("DOMContentLoaded", () => {
    setupInviteBanner();
    wireDownloadLinks();
    setupLanguageSwitcher();
    setupLightbox();
    applyStaticTranslations();
    renderTour();
  });
})();
