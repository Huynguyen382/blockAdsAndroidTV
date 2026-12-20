/* BlockAdsTV — ad_dom_fallback.js
 * CSS cosmetic ad hiding + lightweight SSAI / leftover ad playback fallback.
 * Safely mutes and skips/seeks ONLY when .ad-showing or .ad-interrupting is active.
 * Restores original video.muted state when the ad finishes.
 */
(function (root) {
  'use strict';

  var ns = root.__blockAdsTv || {};
  root.__blockAdsTv = ns;

  if (ns.__adDomFallbackReady) {
    return;
  }
  ns.__adDomFallbackReady = true;

  var STYLE_ID = 'blockadstv-ad-hide-css';
  var TV_UX_STYLE_ID = 'blockadstv-tv-ux-css';
  var PREMIUM_BADGE_ATTR = 'data-blockadstv-premium';
  var CHECK_INTERVAL_MS = 500;
  var OBSERVER_DEBOUNCE_MS = 200;

  var TV_UX_CSS = [
    'html, body {',
    '  background-color: #0F0F0F !important;',
    '  overflow: hidden !important;',
    '  user-select: none !important;',
    '  -webkit-user-select: none !important;',
    '  -webkit-tap-highlight-color: transparent !important;',
    '}',
    'input, textarea, [contenteditable="true"] {',
    '  user-select: text !important;',
    '  -webkit-user-select: text !important;',
    '}',
    '[' + PREMIUM_BADGE_ATTR + '="badge"] {',
    '  display: inline-flex !important;',
    '  align-items: center !important;',
    '  gap: 6px !important;',
    '  margin-left: 8px !important;',
    '  padding: 2px 8px !important;',
    '  border-radius: 4px !important;',
    '  background: #FF0000 !important;',
    '  color: #FFFFFF !important;',
    '  font-family: "Roboto", "YouTube Sans", Arial, sans-serif !important;',
    '  font-size: 13px !important;',
    '  font-weight: 700 !important;',
    '  letter-spacing: 0.4px !important;',
    '  line-height: 1.2 !important;',
    '  vertical-align: middle !important;',
    '  pointer-events: none !important;',
    '  flex-shrink: 0 !important;',
    '}'
  ].join('\n');

  var HIDE_CSS = [
    'ytlr-ad-slot-renderer,',
    'ytd-ad-slot-renderer,',
    'ytd-in-feed-ad-layout-renderer,',
    'ytd-display-ad-renderer,',
    'ytd-statement-banner-renderer,',
    'ytd-action-companion-ad-renderer,',
    'ytd-banner-promo-renderer,',
    'ytd-primetime-promo-renderer,',
    'ytd-promoted-sparkles-web-renderer,',
    'ytd-promoted-sparkles-text-search-renderer,',
    'ytd-rich-item-renderer:has(ytd-ad-slot-renderer),',
    'yt-promoted-video-renderer,',
    'ytlr-mealbar-promo-renderer,',
    'ytd-mealbar-promo-renderer,',
    'ytlr-promo-banner-renderer,',
    'ytlr-upsell-dialog-renderer,',
    'ytd-upsell-dialog-renderer,',
    'ytd-survey-trigger-renderer,',
    'yt-survey-view-model,',
    'ytlr-mealbar-promo-renderer [aria-label*="Premium"],',
    'ytlr-promo-banner-renderer [aria-label*="Premium"],',
    'ytlr-upsell-dialog-renderer [aria-label*="Premium"],',
    '.ytp-ad-overlay-container,',
    '.ytp-ad-message-container,',
    '.ytp-ad-action-interstitial {',
    '  display: none !important;',
    '  visibility: hidden !important;',
    '  height: 0 !important;',
    '  overflow: hidden !important;',
    '}'
  ].join('\n');

  var wasAdActive = false;
  var savedMuted = null;
  var intervalId = null;
  var observer = null;
  var debounceTimer = null;
  var premiumBadgeApplied = false;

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
      // Ignore
    }
  }

  function injectTvUxCss() {
    if (typeof document === 'undefined') {
      return;
    }
    if (document.getElementById(TV_UX_STYLE_ID)) {
      return;
    }
    var target = document.head || document.documentElement;
    if (!target) {
      return;
    }
    var styleEl = document.createElement('style');
    styleEl.id = TV_UX_STYLE_ID;
    styleEl.type = 'text/css';
    styleEl.textContent = TV_UX_CSS;
    target.appendChild(styleEl);
  }

  function applyPremiumBadge() {
    try {
      if (typeof document === 'undefined') {
        return false;
      }
      var selectors = [
        'ytlr-app-header-logo',
        '.ytlr-logo',
        'ytd-topbar-logo-renderer',
        '#logo'
      ];
      var logo = null;
      for (var i = 0; i < selectors.length; i++) {
        logo = document.querySelector(selectors[i]);
        if (logo) {
          break;
        }
      }
      if (!logo) {
        return false;
      }
      if (logo.getAttribute(PREMIUM_BADGE_ATTR) === 'applied' ||
          logo.querySelector('[' + PREMIUM_BADGE_ATTR + '="badge"]')) {
        return true;
      }
      var badge = document.createElement('span');
      badge.setAttribute(PREMIUM_BADGE_ATTR, 'badge');
      badge.setAttribute('aria-hidden', 'true');
      badge.textContent = 'Premium';
      logo.setAttribute(PREMIUM_BADGE_ATTR, 'applied');
      logo.appendChild(badge);
      premiumBadgeApplied = true;
      return true;
    } catch (_) {
      return false;
    }
  }

  function injectCss() {
    if (typeof document === 'undefined') {
      return;
    }
    injectTvUxCss();
    if (!isAdBlockEnabled()) {
      removeCss();
      return;
    }
    if (document.getElementById(STYLE_ID)) {
      return;
    }
    var target = document.head || document.documentElement;
    if (!target) {
      return;
    }
    var styleEl = document.createElement('style');
    styleEl.id = STYLE_ID;
    styleEl.type = 'text/css';
    styleEl.textContent = HIDE_CSS;
    target.appendChild(styleEl);
  }

  function removeCss() {
    if (typeof document === 'undefined') {
      return;
    }
    var existing = document.getElementById(STYLE_ID);
    if (existing && existing.parentNode) {
      existing.parentNode.removeChild(existing);
    }
  }

  function findPlayerContainer() {
    if (typeof document === 'undefined') {
      return null;
    }
    return document.querySelector('.html5-video-player') ||
      document.getElementById('movie_player') ||
      null;
  }

  function findVideo() {
    if (typeof document === 'undefined') {
      return null;
    }
    return document.querySelector('video.html5-main-video') ||
      document.querySelector('video') ||
      null;
  }

  function isAdShowingInPlayer(player) {
    if (!player || !player.classList) {
      return false;
    }
    return player.classList.contains('ad-showing') ||
      player.classList.contains('ad-interrupting');
  }

  function tryClickSkipButton() {
    if (typeof document === 'undefined') {
      return false;
    }
    var selectors = [
      '.ytp-ad-skip-button-modern',
      '.ytp-ad-skip-button',
      '.ytp-skip-ad-button',
      'button[aria-label*="Skip Ad"]',
      'button[aria-label*="Bỏ qua quảng cáo"]'
    ];
    for (var i = 0; i < selectors.length; i++) {
      var btn = document.querySelector(selectors[i]);
      if (btn && typeof btn.click === 'function') {
        btn.click();
        return true;
      }
    }
    return false;
  }

  function restoreMute(video) {
    if (wasAdActive) {
      if (video && savedMuted !== null) {
        try {
          video.muted = savedMuted;
        } catch (_) {
          // Ignore
        }
      }
      wasAdActive = false;
      savedMuted = null;
    }
  }

  function checkAdState() {
    try {
      var video = findVideo();
      if (!isAdBlockEnabled()) {
        restoreMute(video);
        return;
      }

      if (!video) {
        return;
      }

      var player = findPlayerContainer();
      var adShowing = isAdShowingInPlayer(player);

      if (adShowing) {
        if (!wasAdActive) {
          savedMuted = Boolean(video.muted);
          wasAdActive = true;
        }
        if (!video.muted) {
          video.muted = true;
        }

        var clicked = tryClickSkipButton();
        if (clicked) {
          safeLog('ad_dom_fallback: clicked skip button');
          return;
        }

        // Safely seek to end ONLY when .ad-showing is active and duration is
        // a finite positive number (never seek regular videos, live streams, or Shorts)
        var isStrictAdShowing = player && player.classList && player.classList.contains('ad-showing');
        var dur = video.duration;
        if (isStrictAdShowing && typeof dur === 'number' && isFinite(dur) && dur > 0) {
          var targetTime = Math.max(0, dur - 0.1);
          if (video.currentTime < targetTime) {
            video.currentTime = targetTime;
            safeLog('ad_dom_fallback: fast-forwarded ad to ' + targetTime.toFixed(2));
          }
        }
      } else {
        restoreMute(video);
      }
    } catch (e) {
      safeLog('ad_dom_fallback check error: ' + (e && e.message ? e.message : e));
    }
  }

  function startObserver() {
    if (typeof MutationObserver !== 'function' || typeof document === 'undefined') {
      return;
    }
    if (observer) {
      return;
    }
    var target = document.documentElement;
    if (!target) {
      return;
    }
    observer = new MutationObserver(function () {
      if ((!isAdBlockEnabled() && premiumBadgeApplied) || debounceTimer !== null) {
        return;
      }
      debounceTimer = setTimeout(function () {
        debounceTimer = null;
        if (!premiumBadgeApplied) {
          applyPremiumBadge();
        }
        if (isAdBlockEnabled()) {
          checkAdState();
        }
      }, OBSERVER_DEBOUNCE_MS);
    });
    observer.observe(target, {
      attributes: true,
      attributeFilter: ['class'],
      childList: true,
      subtree: true
    });
  }

  function startLoop() {
    if (intervalId !== null) {
      return;
    }
    intervalId = setInterval(function () {
      if (!isAdBlockEnabled()) {
        restoreMute(findVideo());
        return;
      }
      if (findVideo()) {
        checkAdState();
      }
    }, CHECK_INTERVAL_MS);
  }

  function init() {
    injectCss();
    applyPremiumBadge();
    startLoop();
    startObserver();

    if (typeof ns.onConfigChange === 'function') {
      ns.onConfigChange(function (cfg) {
        if (cfg && cfg.adBlockEnabled) {
          injectCss();
        } else {
          removeCss();
          restoreMute(findVideo());
        }
      });
    }
  }

  try {
    if (typeof document !== 'undefined') {
      if (document.readyState === 'loading') {
        document.addEventListener('DOMContentLoaded', init, { once: true });
      } else {
        init();
      }
    }
  } catch (e) {
    safeLog('ad_dom_fallback init error: ' + (e && e.message ? e.message : e));
  }

  ns.adFallback = {
    checkAdState: checkAdState,
    injectCss: injectCss,
    removeCss: removeCss,
    applyPremiumBadge: applyPremiumBadge
  };
})(typeof window !== 'undefined' ? window : globalThis);
