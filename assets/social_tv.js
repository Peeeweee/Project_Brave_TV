(function () {
  if (document.getElementById('btv-social-tv-css')) return;

  const host = (location.hostname || '').toLowerCase();
  let css = '';

  // 1. TikTok TV Optimization (inspired by TikTok-TV-Plus & FixTok)
  if (host.includes('tiktok.com')) {
    css = `
      html, body {
        background: #0A0A0C !important;
        color-scheme: dark !important;
      }
      /* Hide Get App banners, QR download promos, and login-nag overlays */
      [data-e2e="get-app-button"],
      [class*="DivGetApp"],
      [class*="DivDownloadApp"],
      [class*="DivFooterContainer"],
      [data-e2e="login-banner"],
      #login-modal-overlay {
        display: none !important;
      }
      /* Compact left rail so vertical video takes center stage on 1080p TV */
      [data-e2e="nav-side-bar"],
      [class*="DivSideNavContainer"] {
        width: 185px !important;
        min-width: 185px !important;
      }
      /* Maximize video clarity & clean dark framing */
      video {
        max-height: 92vh !important;
        border-radius: 10px !important;
      }
    `;
  }

  // 2. Instagram TV Optimization (inspired by jkluch Instagram Video Tools)
  else if (host.includes('instagram.com')) {
    css = `
      html, body {
        background: #0A0A0C !important;
        color-scheme: dark !important;
      }
      /* Hide right-hand "Suggested for you" sidebar, footers, and Open App banners */
      footer,
      [role="contentinfo"],
      aside,
      div[class*="x1iyjqo2"] > div:last-child a[href*="/explore/people/"] {
        display: none !important;
      }
      /* Center feed & Reels cleanly on 1080p TV */
      main[role="main"] {
        margin: 0 auto !important;
        max-width: 960px !important;
      }
      video {
        max-height: 88vh !important;
        border-radius: 8px !important;
      }
    `;
  }

  // 3. Facebook Web / Watch / Reels TV Optimization (inspired by pyxis3-ai Clean Feed)
  else if (host.includes('facebook.com')) {
    css = `
      html, body {
        background: #121316 !important;
        color-scheme: dark !important;
      }
      /* Hide right-hand Contacts / Sponsored / Birthdays sidebar so Feed & Reels expand */
      [role="complementary"] {
        display: none !important;
      }
      [role="main"] {
        max-width: 1080px !important;
        margin: 0 auto !important;
      }
      video {
        max-height: 88vh !important;
        border-radius: 8px !important;
      }
    `;
  }

  // 4. Snapchat Web / Spotlight TV Optimization
  else if (host.includes('snapchat.com')) {
    css = `
      html, body {
        background: #0A0A0C !important;
        color-scheme: dark !important;
      }
      [class*="DownloadBanner"],
      [class*="PromoBanner"],
      footer {
        display: none !important;
      }
      video {
        max-height: 90vh !important;
        border-radius: 10px !important;
      }
    `;
  }

  if (!css) return;

  const st = document.createElement('style');
  st.id = 'btv-social-tv-css';
  st.textContent = css + `
    ::-webkit-scrollbar { width: 6px !important; height: 6px !important; }
    ::-webkit-scrollbar-thumb { background: #2E313D !important; border-radius: 3px !important; }
  `;
  (document.head || document.documentElement).appendChild(st);

  // Auto-unmute active video on first user interaction & provide clean Next/Prev Reel helper
  window.__btvSocialStep = function (dir) {
    try {
      const key = dir > 0 ? 'ArrowDown' : 'ArrowUp';
      const code = dir > 0 ? 40 : 38;
      document.dispatchEvent(new KeyboardEvent('keydown', { key: key, keyCode: code, which: code, bubbles: true }));
      window.scrollBy({ top: dir * Math.round(window.innerHeight * 0.90), behavior: 'smooth' });
      // Auto-unmute newly visible video if possible
      setTimeout(function () {
        const vids = document.querySelectorAll('video');
        for (let i = 0; i < vids.length; i++) {
          const r = vids[i].getBoundingClientRect();
          if (r.top >= -100 && r.top < window.innerHeight * 0.7 && r.height > 150) {
            vids[i].muted = false;
            if (vids[i].paused) vids[i].play().catch(function () {});
            break;
          }
        }
      }, 350);
    } catch (e) {}
  };
})();
