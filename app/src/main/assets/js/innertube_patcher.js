/* BlockAdsTV — innertube_patcher.js
 * Document-start InnerTube ad stripper.
 * Hooks window.fetch, XMLHttpRequest.prototype (open/send + response/responseText),
 * and JSON.parse with fast-path keyword checks and idempotent guards.
 */
(function (root) {
  'use strict';

  var ns = root.__blockAdsTv || {};
  root.__blockAdsTv = ns;

  if (ns.__innertubePatcherReady) {
    return;
  }
  ns.__innertubePatcherReady = true;

  var INNERTUBE_ENDPOINTS = [
    '/youtubei/v1/player',
    '/youtubei/v1/next',
    '/youtubei/v1/browse',
    '/youtubei/v1/search',
    '/youtubei/v1/reel'
  ];

  // Fast-path keywords checked on raw JSON strings before parsing/traversing
  var AD_KEYWORDS = [
    'adPlacements',
    'playerAds',
    'adSlots',
    'adBreakParams',
    'adBreakHeartbeatParams',
    'adSlotRenderer',
    'promotedSparkles',
    'displayAdRenderer',
    'statementBannerRenderer',
    'actionCompanionAdRenderer',
    'inFeedAdLayoutRenderer',
    'bannerPromoRenderer',
    'primetimePromoRenderer',
    'mealbarPromoRenderer',
    'upsellDialogRenderer',
    'surveyTriggerRenderer'
  ];

  // Top-level / nested object keys to delete from player/next payloads
  var AD_KEYS_TO_DELETE = [
    'adPlacements',
    'playerAds',
    'adSlots',
    'adBreakParams',
    'adBreakHeartbeatParams'
  ];

  // Ad renderer keys — if an object contains any of these keys, remove the
  // key (or drop the wrapping array item)
  var AD_RENDERER_KEYS = [
    'adSlotRenderer',
    'promotedSparklesWebRenderer',
    'promotedSparklesTextSearchRenderer',
    'displayAdRenderer',
    'statementBannerRenderer',
    'actionCompanionAdRenderer',
    'inFeedAdLayoutRenderer',
    'bannerPromoRenderer',
    'primetimePromoRenderer',
    'mealbarPromoRenderer',
    'upsellDialogRenderer',
    'surveyTriggerRenderer'
  ];

  var AD_KEYS_MAP = Object.create(null);
  for (var i = 0; i < AD_KEYS_TO_DELETE.length; i++) {
    AD_KEYS_MAP[AD_KEYS_TO_DELETE[i]] = true;
  }

  var AD_RENDERER_MAP = Object.create(null);
  for (var j = 0; j < AD_RENDERER_KEYS.length; j++) {
    AD_RENDERER_MAP[AD_RENDERER_KEYS[j]] = true;
  }

  function isAdBlockEnabled() {
    var cfg = root.__blockAdsTvConfig;
    if (cfg && typeof cfg.adBlockEnabled === 'boolean') {
      return cfg.adBlockEnabled;
    }
    return true;
  }

  function safeLog(msg) {
    try {
      if (typeof ns.log === 'function') {
        ns.log(msg);
      }
    } catch (_) {
      // Ignore logging errors
    }
  }

  function isTargetEndpoint(url) {
    if (typeof url !== 'string' || url.length === 0) {
      return false;
    }
    for (var k = 0; k < INNERTUBE_ENDPOINTS.length; k++) {
      if (url.indexOf(INNERTUBE_ENDPOINTS[k]) !== -1) {
        return true;
      }
    }
    return false;
  }

  function isPlayerEndpoint(url) {
    return typeof url === 'string' && url.indexOf('/youtubei/v1/player') !== -1;
  }

  function containsAdKeyword(rawText) {
    if (typeof rawText !== 'string' || rawText.length < 7) {
      return false;
    }
    for (var k = 0; k < AD_KEYWORDS.length; k++) {
      if (rawText.indexOf(AD_KEYWORDS[k]) !== -1) {
        return true;
      }
    }
    return false;
  }

  function isAdRendererObject(node) {
    if (!node || typeof node !== 'object' || Array.isArray(node)) {
      return false;
    }
    var keys = Object.keys(node);
    for (var k = 0; k < keys.length; k++) {
      if (AD_RENDERER_MAP[keys[k]]) {
        return true;
      }
    }
    // Some feed wrappers nest ad renderers directly under content/item
    if (node.richItemRenderer && typeof node.richItemRenderer === 'object') {
      var content = node.richItemRenderer.content;
      if (content && isAdRendererObject(content)) {
        return true;
      }
    }
    if (node.itemSectionRenderer && Array.isArray(node.itemSectionRenderer.contents)) {
      var contents = node.itemSectionRenderer.contents;
      if (contents.length === 1 && isAdRendererObject(contents[0])) {
        return true;
      }
    }
    return false;
  }

  function stripAdsRecursive(node, seen) {
    if (!node || typeof node !== 'object') {
      return node;
    }
    if (seen.has(node)) {
      return node;
    }
    seen.add(node);

    if (Array.isArray(node)) {
      var writeIdx = 0;
      for (var a = 0; a < node.length; a++) {
        var item = node[a];
        if (item && typeof item === 'object' && isAdRendererObject(item)) {
          continue;
        }
        stripAdsRecursive(item, seen);
        node[writeIdx++] = item;
      }
      node.length = writeIdx;
      return node;
    }

    var keys = Object.keys(node);
    for (var k = 0; k < keys.length; k++) {
      var key = keys[k];
      if (AD_KEYS_MAP[key] || AD_RENDERER_MAP[key]) {
        try {
          delete node[key];
        } catch (_) {
          // Ignore non-configurable properties
        }
        continue;
      }
      var val = node[key];
      if (val && typeof val === 'object') {
        stripAdsRecursive(val, seen);
      }
    }
    return node;
  }

  function stripAds(payload, endpointUrl) {
    try {
      if (!isAdBlockEnabled()) {
        return payload;
      }
      if (payload === null || payload === undefined || typeof payload !== 'object') {
        return payload;
      }
      var seen = new WeakSet();
      return stripAdsRecursive(payload, seen);
    } catch (e) {
      safeLog('stripAds error (' + (endpointUrl || '') + '): ' + (e && e.message ? e.message : e));
      return payload;
    }
  }

  function notifyPlayerVideoId(data) {
    try {
      if (
        data &&
        typeof data === 'object' &&
        data.videoDetails &&
        typeof data.videoDetails.videoId === 'string' &&
        data.videoDetails.videoId.length > 0 &&
        typeof ns.onPlayerResponse === 'function'
      ) {
        ns.onPlayerResponse(data.videoDetails.videoId);
      }
    } catch (_) {
      // Never break playback
    }
  }

  function extractUrl(input) {
    if (typeof input === 'string') {
      return input;
    }
    if (input && typeof input.url === 'string') {
      return input.url;
    }
    return '';
  }

  function patchJsonText(rawText, url) {
    if (typeof rawText !== 'string' || rawText.length === 0) {
      return rawText;
    }
    var isPlayer = isPlayerEndpoint(url);
    var shouldCheckAds = isAdBlockEnabled() && containsAdKeyword(rawText);
    if (!shouldCheckAds && !isPlayer) {
      return rawText;
    }
    try {
      var parsed = origJsonParse.call(JSON, rawText);
      if (isPlayer) {
        notifyPlayerVideoId(parsed);
      }
      if (shouldCheckAds) {
        stripAds(parsed, url);
        return JSON.stringify(parsed);
      }
      return rawText;
    } catch (_) {
      return rawText;
    }
  }

  // Keep original JSON.parse reference
  var origJsonParse = JSON.parse;

  function installJsonParseHook() {
    if (JSON.parse && JSON.parse.__blockAdsTvHooked) {
      return;
    }
    var patchedParse = function (text, reviver) {
      var result = origJsonParse.call(this, text, reviver);
      try {
        if (
          isAdBlockEnabled() &&
          typeof text === 'string' &&
          containsAdKeyword(text) &&
          result &&
          typeof result === 'object'
        ) {
          stripAds(result, 'JSON.parse');
        }
        if (result && typeof result === 'object' && result.videoDetails && result.videoDetails.videoId) {
          notifyPlayerVideoId(result);
        }
      } catch (_) {
        // Never break JSON.parse callers
      }
      return result;
    };
    patchedParse.__blockAdsTvHooked = true;
    JSON.parse = patchedParse;
  }

  function installFetchHook() {
    if (typeof root.fetch !== 'function' || root.fetch.__blockAdsTvHooked) {
      return;
    }
    var origFetch = root.fetch;
    var patchedFetch = function (input, init) {
      var url = extractUrl(input);
      var promise = origFetch.apply(this, arguments);

      if (!isTargetEndpoint(url)) {
        return promise;
      }

      return promise.then(function (response) {
        try {
          if (!response || typeof response.text !== 'function') {
            return response;
          }
          var contentType = '';
          if (response.headers && typeof response.headers.get === 'function') {
            contentType = response.headers.get('content-type') || '';
          }
          if (contentType && contentType.indexOf('json') === -1) {
            return response;
          }

          var isPlayer = isPlayerEndpoint(url);
          if (!isAdBlockEnabled() && !isPlayer) {
            return response;
          }

          var cloned = typeof response.clone === 'function' ? response.clone() : response;
          return cloned.text().then(function (rawText) {
            var cleanedText = patchJsonText(rawText, url);
            if (cleanedText === rawText) {
              return response;
            }
            if (typeof root.Response === 'function') {
              return new root.Response(cleanedText, {
                status: response.status,
                statusText: response.statusText,
                headers: response.headers
              });
            }
            return response;
          }).catch(function () {
            return response;
          });
        } catch (_) {
          return response;
        }
      });
    };
    patchedFetch.__blockAdsTvHooked = true;
    root.fetch = patchedFetch;
  }

  function installXhrHook() {
    if (typeof root.XMLHttpRequest !== 'function') {
      return;
    }
    var proto = root.XMLHttpRequest.prototype;
    if (!proto || proto.__blockAdsTvHooked) {
      return;
    }
    proto.__blockAdsTvHooked = true;

    var origOpen = proto.open;
    var origSend = proto.send;
    var respTextDesc = Object.getOwnPropertyDescriptor(proto, 'responseText');
    var respDesc = Object.getOwnPropertyDescriptor(proto, 'response');

    proto.open = function (method, url) {
      try {
        this.__blockAdsTvUrl = typeof url === 'string' ? url : String(url || '');
        this.__blockAdsTvPatchedText = undefined;
        this.__blockAdsTvPatchedObj = undefined;
      } catch (_) {
        // Ignore
      }
      return origOpen.apply(this, arguments);
    };

    proto.send = function () {
      try {
        if (this.__blockAdsTvUrl && isPlayerEndpoint(this.__blockAdsTvUrl)) {
          var xhr = this;
          this.addEventListener('load', function () {
            try {
              if (xhr.responseType && xhr.responseType !== 'text') {
                return;
              }
              var text = respTextDesc && respTextDesc.get ? respTextDesc.get.call(xhr) : '';
              if (typeof text === 'string' && text.indexOf('videoDetails') !== -1) {
                var parsed = origJsonParse.call(JSON, text);
                notifyPlayerVideoId(parsed);
              }
            } catch (_) {
              // Ignore
            }
          });
        }
      } catch (_) {
        // Ignore
      }
      return origSend.apply(this, arguments);
    };

    if (respTextDesc && typeof respTextDesc.get === 'function' && respTextDesc.configurable) {
      Object.defineProperty(proto, 'responseText', {
        configurable: true,
        enumerable: respTextDesc.enumerable,
        get: function () {
          var raw = respTextDesc.get.call(this);
          try {
            if (!isTargetEndpoint(this.__blockAdsTvUrl) || typeof raw !== 'string') {
              return raw;
            }
            if (this.__blockAdsTvPatchedText !== undefined) {
              return this.__blockAdsTvPatchedText;
            }
            var cleaned = patchJsonText(raw, this.__blockAdsTvUrl);
            this.__blockAdsTvPatchedText = cleaned;
            return cleaned;
          } catch (_) {
            return raw;
          }
        }
      });
    }

    if (respDesc && typeof respDesc.get === 'function' && respDesc.configurable) {
      Object.defineProperty(proto, 'response', {
        configurable: true,
        enumerable: respDesc.enumerable,
        get: function () {
          var raw = respDesc.get.call(this);
          try {
            if (!isTargetEndpoint(this.__blockAdsTvUrl) || !isAdBlockEnabled()) {
              return raw;
            }
            if (typeof raw === 'string') {
              if (this.__blockAdsTvPatchedText !== undefined) {
                return this.__blockAdsTvPatchedText;
              }
              var cleanedText = patchJsonText(raw, this.__blockAdsTvUrl);
              this.__blockAdsTvPatchedText = cleanedText;
              return cleanedText;
            }
            if (raw && typeof raw === 'object') {
              if (isPlayerEndpoint(this.__blockAdsTvUrl)) {
                notifyPlayerVideoId(raw);
              }
              if (this.__blockAdsTvPatchedObj !== undefined) {
                return this.__blockAdsTvPatchedObj;
              }
              stripAds(raw, this.__blockAdsTvUrl);
              this.__blockAdsTvPatchedObj = raw;
              return raw;
            }
          } catch (_) {
            return raw;
          }
          return raw;
        }
      });
    }
  }

  try {
    installJsonParseHook();
    installFetchHook();
    installXhrHook();
    safeLog('innertube_patcher initialized');
  } catch (e) {
    safeLog('innertube_patcher init error: ' + (e && e.message ? e.message : e));
  }

  // Export clean helpers for Node tests and other modules
  ns.stripAds = stripAds;
  ns.containsAdKeyword = containsAdKeyword;
  ns.isTargetEndpoint = isTargetEndpoint;
  ns.AD_KEYWORDS = AD_KEYWORDS;
  ns.AD_KEYS_TO_DELETE = AD_KEYS_TO_DELETE;
  ns.AD_RENDERER_KEYS = AD_RENDERER_KEYS;
})(typeof window !== 'undefined' ? window : globalThis);
