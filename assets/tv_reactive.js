(function () {
  if (window.__btvReactiveInstalled) return;
  window.__btvReactiveInstalled = true;

  // 1. Ensure clean, centered, zero-overflow desktop viewport on TV
  try {
    let vp = document.querySelector('meta[name="viewport"]');
    if (!vp) {
      vp = document.createElement('meta');
      vp.name = 'viewport';
      (document.head || document.documentElement).appendChild(vp);
    }
    vp.content = 'width=1366, initial-scale=1.0';
  } catch (e) {}

  // 2. Inject Apple tvOS Glowing Focus Ring + Smooth Scroll CSS
  const style = document.createElement('style');
  style.id = 'btv-tv-reactive-css';
  style.textContent = `
    html, body {
      scroll-behavior: smooth !important;
      overflow-x: hidden !important;
    }
    :focus, :focus-visible, [data-btv-focused="true"] {
      outline: 3px solid #FB542B !important;
      outline-offset: 2px !important;
      border-radius: 8px !important;
      scroll-margin-top: 110px !important;
      scroll-margin-bottom: 110px !important;
    }
  `;
  (document.head || document.documentElement).appendChild(style);

  // 3. Make interactive cards & SPA elements (Spotify, Crunchyroll, Google) focusable
  const INTERACTIVE_SELECTOR = [
    'a[href]',
    'button:not([disabled])',
    'input:not([type="hidden"]):not([disabled])',
    'textarea:not([disabled])',
    'select:not([disabled])',
    '[role="button"]',
    '[role="link"]',
    '[role="tab"]',
    '[role="menuitem"]',
    '[role="listitem"]',
    '[data-testid*="card"]',
    '[data-testid*="tracklist-row"]',
    '[class*="browse-card"]',
    '[class*="playable-card"]',
    '[class*="episode-card"]',
    'video'
  ].join(',');

  function markFocusable() {
    try {
      const nodes = document.querySelectorAll(INTERACTIVE_SELECTOR);
      for (let i = 0; i < nodes.length; i++) {
        const el = nodes[i];
        if (!el.hasAttribute('tabindex') && el.offsetWidth > 16 && el.offsetHeight > 16) {
          el.setAttribute('tabindex', '0');
        }
      }
    } catch (e) {}
  }

  markFocusable();

  let markTimer = null;
  const observer = new MutationObserver(() => {
    if (markTimer) return;
    markTimer = setTimeout(() => {
      markTimer = null;
      markFocusable();
    }, 350);
  });
  observer.observe(document.documentElement, { childList: true, subtree: true });

  // 4. Auto-focus first visible element if nothing is focused
  function ensureInitialFocus() {
    const active = document.activeElement;
    if (active && active !== document.body && active !== document.documentElement) return;
    const candidates = document.querySelectorAll('a[href], button, [role="button"], input[type="search"], input[type="text"]');
    for (let i = 0; i < candidates.length; i++) {
      const r = candidates[i].getBoundingClientRect();
      if (r.width >= 30 && r.height >= 24 && r.top >= 0 && r.top < window.innerHeight && r.left >= 0 && r.left < window.innerWidth) {
        candidates[i].focus({ preventScroll: true });
        break;
      }
    }
  }
  setTimeout(ensureInitialFocus, 600);

  // 5. Wire TCL Remote Arrows directly to WICG Spatial Navigation (window.navigate)
  document.addEventListener('keydown', function (e) {
    // Allow normal typing inside text inputs
    const active = document.activeElement;
    const isTextInput = active && (active.tagName === 'INPUT' || active.tagName === 'TEXTAREA' || active.isContentEditable);

    if (e.key === 'ArrowUp' || e.key === 'ArrowDown' || e.key === 'ArrowLeft' || e.key === 'ArrowRight') {
      if (isTextInput && (e.key === 'ArrowLeft' || e.key === 'ArrowRight')) {
        return; // Let user move text caret left/right while typing
      }
      if (!active || active === document.body || active === document.documentElement) {
        ensureInitialFocus();
      }
      if (typeof window.navigate === 'function') {
        const dirMap = {
          ArrowUp: 'up',
          ArrowDown: 'down',
          ArrowLeft: 'left',
          ArrowRight: 'right'
        };
        e.preventDefault();
        try {
          window.navigate(dirMap[e.key]);
          const next = document.activeElement;
          if (next && next !== document.body && typeof next.scrollIntoView === 'function') {
            next.scrollIntoView({ behavior: 'smooth', block: 'center', inline: 'nearest' });
          }
        } catch (err) {}
      }
    } else if (e.key === 'Enter' || e.key === ' ') {
      if (active && active !== document.body && !isTextInput) {
        e.preventDefault();
        active.click();
      }
    }
  }, true);
})();
