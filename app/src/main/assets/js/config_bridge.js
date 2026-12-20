/* BlockAdsTV — config_bridge.js
 * Initializes global configuration defaults, reads initial JSON from
 * AndroidBridge.getConfigJson(), exposes window.__applyBlockAdsConfig(cfg),
 * and notifies registered listeners when configuration changes.
 */
(function (root) {
  'use strict';

  if (root.__blockAdsTv && root.__blockAdsTv.__configBridgeReady) {
    return;
  }

  var DEFAULT_CATEGORIES = [
    'sponsor',
    'intro',
    'outro',
    'selfpromo',
    'interaction',
    'music_offtopic'
  ];

  var DEFAULT_CONFIG = {
    adBlockEnabled: true,
    sponsorBlockEnabled: true,
    toastEnabled: true,
    sbCategories: DEFAULT_CATEGORIES.slice()
  };

  var ns = root.__blockAdsTv || {};
  root.__blockAdsTv = ns;
  ns.__configBridgeReady = true;

  var listeners = [];

  function cloneDefaultConfig() {
    return {
      adBlockEnabled: DEFAULT_CONFIG.adBlockEnabled,
      sponsorBlockEnabled: DEFAULT_CONFIG.sponsorBlockEnabled,
      toastEnabled: DEFAULT_CONFIG.toastEnabled,
      sbCategories: DEFAULT_CONFIG.sbCategories.slice()
    };
  }

  function normalizeConfig(input, base) {
    var out = base ? {
      adBlockEnabled: Boolean(base.adBlockEnabled),
      sponsorBlockEnabled: Boolean(base.sponsorBlockEnabled),
      toastEnabled: Boolean(base.toastEnabled),
      sbCategories: Array.isArray(base.sbCategories)
        ? base.sbCategories.slice()
        : DEFAULT_CATEGORIES.slice()
    } : cloneDefaultConfig();

    var obj = input;
    if (typeof obj === 'string') {
      try {
        obj = JSON.parse(obj);
      } catch (_) {
        return out;
      }
    }

    if (!obj || typeof obj !== 'object') {
      return out;
    }

    if (typeof obj.adBlockEnabled === 'boolean') {
      out.adBlockEnabled = obj.adBlockEnabled;
    }
    if (typeof obj.sponsorBlockEnabled === 'boolean') {
      out.sponsorBlockEnabled = obj.sponsorBlockEnabled;
    }
    if (typeof obj.toastEnabled === 'boolean') {
      out.toastEnabled = obj.toastEnabled;
    }
    if (Array.isArray(obj.sbCategories)) {
      var cats = [];
      for (var i = 0; i < obj.sbCategories.length; i++) {
        var c = obj.sbCategories[i];
        if (typeof c === 'string' && c.length > 0 && cats.indexOf(c) === -1) {
          cats.push(c);
        }
      }
      out.sbCategories = cats;
    }

    return out;
  }

  function safeLog(message) {
    try {
      if (root.AndroidBridge && typeof root.AndroidBridge.logDebug === 'function') {
        root.AndroidBridge.logDebug(String(message));
      }
    } catch (_) {
      // Never break page scripts on logging failure
    }
  }

  var currentConfig = normalizeConfig(root.__blockAdsTvConfig, cloneDefaultConfig());

  // Attempt synchronous initial config read from native AndroidBridge
  try {
    if (root.AndroidBridge && typeof root.AndroidBridge.getConfigJson === 'function') {
      var raw = root.AndroidBridge.getConfigJson();
      if (raw && typeof raw === 'string') {
        currentConfig = normalizeConfig(raw, currentConfig);
      }
    }
  } catch (e) {
    safeLog('config_bridge init error: ' + (e && e.message ? e.message : e));
  }

  root.__blockAdsTvConfig = currentConfig;

  function notifyListeners(cfg) {
    for (var i = 0; i < listeners.length; i++) {
      try {
        listeners[i](cfg);
      } catch (e) {
        safeLog('config listener error: ' + (e && e.message ? e.message : e));
      }
    }
  }

  function applyConfig(configObj) {
    try {
      currentConfig = normalizeConfig(configObj, currentConfig);
      root.__blockAdsTvConfig = currentConfig;
      notifyListeners(currentConfig);
      safeLog('config updated: adBlock=' + currentConfig.adBlockEnabled +
        ', sb=' + currentConfig.sponsorBlockEnabled +
        ', toast=' + currentConfig.toastEnabled);
      return currentConfig;
    } catch (e) {
      safeLog('__applyBlockAdsConfig error: ' + (e && e.message ? e.message : e));
      return currentConfig;
    }
  }

  root.__applyBlockAdsConfig = applyConfig;

  ns.DEFAULT_CONFIG = DEFAULT_CONFIG;
  ns.getConfig = function () {
    return root.__blockAdsTvConfig || currentConfig;
  };
  ns.onConfigChange = function (fn) {
    if (typeof fn === 'function' && listeners.indexOf(fn) === -1) {
      listeners.push(fn);
    }
  };
  ns.log = safeLog;
  ns.applyConfig = applyConfig;
})(typeof window !== 'undefined' ? window : globalThis);
