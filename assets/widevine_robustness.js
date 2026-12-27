(function () {
  if (window.__btvWidevineShim || !navigator.requestMediaKeySystemAccess) return;
  window.__btvWidevineShim = true;

  const orig = navigator.requestMediaKeySystemAccess.bind(navigator);
  navigator.requestMediaKeySystemAccess = function (keySystem, configs) {
    return orig(keySystem, configs).catch(function (err) {
      if (!keySystem || keySystem.indexOf('widevine') < 0 || !Array.isArray(configs)) {
        throw err;
      }
      // Fallback SW_SECURE_DECODE / HW_SECURE_* -> SW_SECURE_CRYPTO (L3 supported by Android WebView)
      const relaxed = configs.map(function (cfg) {
        const copy = Object.assign({}, cfg);
        if (Array.isArray(copy.videoCapabilities)) {
          copy.videoCapabilities = copy.videoCapabilities.map(function (cap) {
            return Object.assign({}, cap, { robustness: 'SW_SECURE_CRYPTO' });
          });
        }
        if (Array.isArray(copy.audioCapabilities)) {
          copy.audioCapabilities = copy.audioCapabilities.map(function (cap) {
            return Object.assign({}, cap, { robustness: 'SW_SECURE_CRYPTO' });
          });
        }
        return copy;
      });
      return orig(keySystem, relaxed);
    });
  };
})();
