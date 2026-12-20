/* BlockAdsTV — sponsorblock.js
 * Detects current videoId, requests segments via native AndroidBridge
 * (NEVER calls sponsor.ajay.app directly from JS to avoid CORS/CSP),
 * receives segments via window.__onSponsorSegments(videoId, segmentsArray),
 * and skips matched segments on video 'timeupdate' with a TV toast.
 */
(function (root) {
  'use strict';

  var ns = root.__blockAdsTv || {};
  root.__blockAdsTv = ns;

  if (ns.__sponsorBlockReady) {
    return;
  }
  ns.__sponsorBlockReady = true;

  var CATEGORY_LABELS = {
    sponsor: 'Đã bỏ qua đoạn tài trợ',
    intro: 'Đã bỏ qua đoạn mở đầu',
    outro: 'Đã bỏ qua đoạn kết thúc',
    selfpromo: 'Đã bỏ qua đoạn tự quảng bá',
    interaction: 'Đã bỏ qua đoạn kêu gọi tương tác',
    music_offtopic: 'Đã bỏ qua đoạn không phải nhạc'
  };

  var VIDEO_CHECK_INTERVAL_MS = 1000;
  var END_MARGIN_SECONDS = 0.3;

  var currentVideoId = null;
  var requestedVideoIds = Object.create(null);
  var segmentsByVideoId = Object.create(null);
  var skippedKeysForCurrentVideo = Object.create(null);
  var boundVideo = null;
  var timeUpdateHandler = null;
  var lastSponsorBlockEnabled = isSponsorBlockEnabled();
  var lastCategoriesKey = getCategoriesKey(getConfig().sbCategories);

  function getCategoriesKey(cats) {
    if (!Array.isArray(cats)) {
      return '';
    }
    return cats.slice().sort().join(',');
  }

  function getConfig() {
    var cfg = root.__blockAdsTvConfig;
    if (cfg && typeof cfg === 'object') {
      return cfg;
    }
    return {
      adBlockEnabled: true,
      sponsorBlockEnabled: true,
      toastEnabled: true,
      sbCategories: ['sponsor', 'intro', 'outro', 'selfpromo', 'interaction', 'music_offtopic']
    };
  }

  function isSponsorBlockEnabled() {
    var cfg = getConfig();
    return cfg.sponsorBlockEnabled !== false;
  }

  function safeLog(msg) {
    try {
      if (typeof ns.log === 'function') {
        ns.log(msg);
      }
    } catch (_) {
      // Ignore
    }
  }

  function getCategoryLabel(category) {
    return CATEGORY_LABELS[category] || ('Đã bỏ qua đoạn ' + String(category || 'tài trợ'));
  }

  function makeSegmentKey(seg) {
    return String(seg.category || '') + ':' +
      Number(seg.startTime).toFixed(2) + '-' +
      Number(seg.endTime).toFixed(2);
  }

  function isCategoryEnabled(category, enabledCategories) {
    if (!Array.isArray(enabledCategories)) {
      return true;
    }
    return enabledCategories.indexOf(category) !== -1;
  }

  /**
   * Pure helper for matching a SponsorBlock segment at currentTime.
   * Exported on window.__blockAdsTv.sponsorBlock for Node unit testing.
   */
  function findSkipSegment(segments, currentTime, enabledCategories, skippedKeys) {
    if (!Array.isArray(segments) || segments.length === 0) {
      return null;
    }
    if (typeof currentTime !== 'number' || !isFinite(currentTime)) {
      return null;
    }
    for (var i = 0; i < segments.length; i++) {
      var seg = segments[i];
      if (!seg || typeof seg !== 'object') {
        continue;
      }
      var action = seg.actionType || 'skip';
      if (action !== 'skip') {
        continue;
      }
      var start = Number(seg.startTime);
      var end = Number(seg.endTime);
      if (!isFinite(start) || !isFinite(end) || end <= start) {
        continue;
      }
      if (!isCategoryEnabled(seg.category, enabledCategories)) {
        continue;
      }
      var key = makeSegmentKey(seg);
      if (skippedKeys && skippedKeys[key]) {
        continue;
      }
      if (currentTime >= start && currentTime <= end - END_MARGIN_SECONDS) {
        return {
          segment: seg,
          key: key,
          label: getCategoryLabel(seg.category)
        };
      }
    }
    return null;
  }

  function extractVideoIdFromUrl(href) {
    if (typeof href !== 'string' || href.length === 0) {
      return null;
    }
    var match = href.match(/[?&#]v=([a-zA-Z0-9_-]{5,20})/);
    return match ? match[1] : null;
  }

  function detectVideoId() {
    try {
      if (root.location && root.location.href) {
        var fromUrl = extractVideoIdFromUrl(root.location.href);
        if (fromUrl) {
          return fromUrl;
        }
      }
      if (
        root.ytInitialPlayerResponse &&
        root.ytInitialPlayerResponse.videoDetails &&
        typeof root.ytInitialPlayerResponse.videoDetails.videoId === 'string'
      ) {
        return root.ytInitialPlayerResponse.videoDetails.videoId;
      }
    } catch (_) {
      // Ignore
    }
    return null;
  }

  function requestSegmentsForVideo(videoId) {
    if (!videoId || !isSponsorBlockEnabled()) {
      return;
    }
    var cfg = getConfig();
    if (Array.isArray(cfg.sbCategories) && cfg.sbCategories.length === 0) {
      return;
    }
    if (requestedVideoIds[videoId]) {
      return;
    }
    try {
      if (root.AndroidBridge && typeof root.AndroidBridge.fetchSponsorSegments === 'function') {
        requestedVideoIds[videoId] = true;
        safeLog('sponsorblock: requesting segments for ' + videoId);
        root.AndroidBridge.fetchSponsorSegments(videoId);
      }
    } catch (e) {
      delete requestedVideoIds[videoId];
      safeLog('sponsorblock bridge error: ' + (e && e.message ? e.message : e));
    }
  }

  function setCurrentVideoId(videoId) {
    if (!videoId || typeof videoId !== 'string') {
      return;
    }
    if (videoId !== currentVideoId) {
      currentVideoId = videoId;
      skippedKeysForCurrentVideo = Object.create(null);
      requestSegmentsForVideo(videoId);
    }
  }

  function onTimeUpdate(event) {
    try {
      if (!isSponsorBlockEnabled() || !currentVideoId) {
        return;
      }
      var video = event && event.target ? event.target : boundVideo;
      if (!video) {
        return;
      }
      var segments = segmentsByVideoId[currentVideoId];
      if (!segments || segments.length === 0) {
        return;
      }
      var cfg = getConfig();
      var hit = findSkipSegment(
        segments,
        video.currentTime,
        cfg.sbCategories,
        skippedKeysForCurrentVideo
      );
      if (!hit) {
        return;
      }

      skippedKeysForCurrentVideo[hit.key] = true;
      var targetTime = Number(hit.segment.endTime);
      if (isFinite(video.duration) && video.duration > 0 && targetTime > video.duration) {
        targetTime = video.duration;
      }
      video.currentTime = targetTime;
      safeLog('sponsorblock: skipped ' + hit.key + ' -> ' + targetTime.toFixed(2));

      if (typeof root.__showBlockAdsToast === 'function') {
        root.__showBlockAdsToast(hit.label, 3000);
      }
    } catch (e) {
      safeLog('sponsorblock timeupdate error: ' + (e && e.message ? e.message : e));
    }
  }

  function ensureVideoListener() {
    if (typeof document === 'undefined') {
      return;
    }
    var video = document.querySelector('video.html5-main-video') ||
      document.querySelector('video');
    if (video === boundVideo) {
      return;
    }
    if (boundVideo && timeUpdateHandler) {
      try {
        boundVideo.removeEventListener('timeupdate', timeUpdateHandler);
      } catch (_) {
        // Ignore
      }
    }
    boundVideo = video;
    if (boundVideo) {
      timeUpdateHandler = onTimeUpdate;
      boundVideo.addEventListener('timeupdate', timeUpdateHandler);
    }
  }

  // Called by Kotlin on Main thread with array of {startTime, endTime, category, actionType}
  root.__onSponsorSegments = function (videoId, segmentsArray) {
    try {
      if (typeof videoId !== 'string' || !videoId) {
        return;
      }
      var list = Array.isArray(segmentsArray) ? segmentsArray : [];
      segmentsByVideoId[videoId] = list;
      safeLog('sponsorblock: received ' + list.length + ' segments for ' + videoId);
    } catch (e) {
      safeLog('__onSponsorSegments error: ' + (e && e.message ? e.message : e));
    }
  };

  // Hook called by innertube_patcher.js when /youtubei/v1/player is intercepted
  ns.onPlayerResponse = function (videoId) {
    setCurrentVideoId(videoId);
  };

  // React to config changes (e.g. SponsorBlock toggled ON or categories changed mid-video)
  if (typeof ns.onConfigChange === 'function') {
    ns.onConfigChange(function (cfg) {
      var nowEnabled = cfg ? cfg.sponsorBlockEnabled !== false : isSponsorBlockEnabled();
      var nowCategoriesKey = getCategoriesKey(cfg ? cfg.sbCategories : getConfig().sbCategories);
      var flippedOn = !lastSponsorBlockEnabled && nowEnabled;
      var categoriesChanged = nowCategoriesKey !== lastCategoriesKey;

      lastSponsorBlockEnabled = nowEnabled;
      lastCategoriesKey = nowCategoriesKey;

      if (flippedOn || categoriesChanged) {
        requestedVideoIds = Object.create(null);
        if (nowEnabled && currentVideoId) {
          skippedKeysForCurrentVideo = Object.create(null);
          requestSegmentsForVideo(currentVideoId);
        }
      }
    });
  }

  function tick() {
    var detected = detectVideoId();
    if (detected) {
      setCurrentVideoId(detected);
    }
    ensureVideoListener();
  }

  try {
    if (typeof document !== 'undefined') {
      setInterval(tick, VIDEO_CHECK_INTERVAL_MS);
      root.addEventListener('hashchange', tick);
      root.addEventListener('popstate', tick);
      if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', tick, { once: true });
      } else {
        tick();
      }
    }
  } catch (e) {
    safeLog('sponsorblock init error: ' + (e && e.message ? e.message : e));
  }

  ns.sponsorBlock = {
    findSkipSegment: findSkipSegment,
    extractVideoIdFromUrl: extractVideoIdFromUrl,
    getCategoryLabel: getCategoryLabel,
    makeSegmentKey: makeSegmentKey,
    setCurrentVideoId: setCurrentVideoId,
    resetSessionForTest: function () {
      currentVideoId = null;
      requestedVideoIds = Object.create(null);
      segmentsByVideoId = Object.create(null);
      skippedKeysForCurrentVideo = Object.create(null);
    }
  };
})(typeof window !== 'undefined' ? window : globalThis);
