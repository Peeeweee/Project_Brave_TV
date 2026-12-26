(function () {
  if (document.getElementById('btv-site-polish-css')) return;

  const host = (location.hostname || '').toLowerCase();
  let extraCss = '';

  // Crunchyroll clean living-room polish
  if (host.includes('crunchyroll.com')) {
    extraCss += `
      footer, .erc-footer, [data-t="marketing-banner"], [class*="promo-banner"] {
        display: none !important;
      }
      body { background: #0D0E12 !important; }
    `;
  }

  // AnimePahe clean living-room polish
  if (host.includes('animepahe')) {
    extraCss += `
      footer, .alert-top-ann, .share-buttons, [class*="ad-"], [id*="ad-"] {
        display: none !important;
      }
      body { background: #101115 !important; }
    `;
  }

  // Universal Cookie Consent & GDPR Banner Killer (zero DOM polling overhead)
  const css = `
    #onetrust-banner-sdk,
    #onetrust-consent-sdk,
    #CybotCookiebotDialog,
    .qc-cmp2-container,
    #didomi-host,
    .fc-consent-root,
    [id*="cookie-banner"],
    [class*="cookie-banner"],
    [id*="cookie-consent"],
    [class*="cookie-consent"],
    [aria-label*="cookie" i][role="dialog"] {
      display: none !important;
      visibility: hidden !important;
      pointer-events: none !important;
    }
    ${extraCss}
  `;

  const st = document.createElement('style');
  st.id = 'btv-site-polish-css';
  st.textContent = css;
  (document.head || document.documentElement).appendChild(st);
})();
