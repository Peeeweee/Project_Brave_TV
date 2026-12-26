(function () {
  if (document.getElementById('btv-spotify-tv-css')) return;

  const style = document.createElement('style');
  style.id = 'btv-spotify-tv-css';
  style.textContent = `
    /* Authentic Spotify TV Living-Room Refinement (matte dark, zero AI slop) */
    :root {
      --left-sidebar-width: 224px !important;
      --panel-gap: 10px !important;
    }

    html, body {
      background: #0B0B0D !important;
    }

    /* 1. Strip web-only topbar clutter (Premium, Support, Download, Install App) */
    a[href*="/premium"],
    a[href*="support.spotify.com"],
    a[href*="/download"],
    [data-testid="upgrade-button"],
    [data-testid="install-app-button"] {
      display: none !important;
    }

    /* Give the search bar generous living-room width */
    form[role="search"],
    [data-testid="search-input"] {
      min-width: 340px !important;
    }

    /* 2. Remove the bottom purple/blue "Preview of Spotify" signup banner */
    [data-testid="signup-bar"],
    footer[data-testid="footer-div"],
    div[class*="SignupBar"],
    div[style*="linear-gradient"][style*="af2896"] {
      display: none !important;
    }

    /* 3. Clean left sidebar: hide legal/cookie clutter so playlists have room */
    [data-testid="left-sidebar-legal-links"],
    nav a[href*="/legal"],
    nav a[href*="/privacy"],
    nav a[href*="/accessibility"],
    nav a[href*="cookies"],
    [data-testid="language-selection-button"] {
      display: none !important;
    }

    /* 4. Crisp matte dark surfaces & generous card grid */
    #main,
    .Root__main-view {
      background: #121215 !important;
      border-radius: 12px !important;
    }

    .Root__nav-bar {
      width: 224px !important;
      min-width: 224px !important;
    }

    /* 5. Clear couch-visible Spotify Green hover & focus ring */
    [data-testid="grid-container"] > div:hover,
    [data-testid="tracklist-row"]:hover,
    [role="listitem"]:hover {
      background: #1E1E24 !important;
      outline: 2px solid #1DB954 !important;
      outline-offset: -2px !important;
      border-radius: 8px !important;
    }

    /* 6. Clean, readable Now Playing footer bar */
    [data-testid="now-playing-bar"] {
      height: 82px !important;
      background: #0F0F12 !important;
      border-top: 1px solid #24242B !important;
      padding: 0 20px !important;
    }

    /* Hide scrollbar clutter on TV */
    ::-webkit-scrollbar {
      width: 6px !important;
      height: 6px !important;
    }
    ::-webkit-scrollbar-thumb {
      background: #2C2C35 !important;
      border-radius: 3px !important;
    }
  `;
  (document.head || document.documentElement).appendChild(style);
})();
