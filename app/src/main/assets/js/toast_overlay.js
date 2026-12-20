/* BlockAdsTV — toast_overlay.js
 * Lightweight TV-scaled floating toast overlay for 10-foot viewing distance.
 * Exposes window.__showBlockAdsToast(message, durationMs).
 */
(function (root) {
  'use strict';

  var ns = root.__blockAdsTv || {};
  root.__blockAdsTv = ns;

  if (ns.__toastOverlayReady) {
    return;
  }
  ns.__toastOverlayReady = true;

  var TOAST_ID = 'blockadstv-toast-overlay';
  var DEFAULT_DURATION_MS = 3000;
  var hideTimer = null;

  function isToastEnabled() {
    var cfg = root.__blockAdsTvConfig;
    if (cfg && typeof cfg.toastEnabled === 'boolean') {
      return cfg.toastEnabled;
    }
    return true;
  }

  function ensureToastElement() {
    if (typeof document === 'undefined') {
      return null;
    }
    var existing = document.getElementById(TOAST_ID);
    if (existing) {
      return existing;
    }
    var parent = document.body || document.documentElement;
    if (!parent) {
      return null;
    }

    var el = document.createElement('div');
    el.id = TOAST_ID;
    el.setAttribute('role', 'status');
    el.setAttribute('aria-live', 'polite');

    var style = el.style;
    style.position = 'fixed';
    style.left = '48px';
    style.bottom = '48px';
    style.zIndex = '2147483647';
    style.pointerEvents = 'none';
    style.maxWidth = '52vw';
    style.padding = '14px 24px';
    style.borderRadius = '10px';
    style.background = 'rgba(18, 18, 24, 0.88)';
    style.border = '1px solid rgba(255, 255, 255, 0.16)';
    style.boxShadow = '0 6px 24px rgba(0, 0, 0, 0.5)';
    style.color = '#F5F7FA';
    style.fontFamily = '"Roboto", "YouTube Sans", Arial, sans-serif';
    style.fontSize = '22px';
    style.fontWeight = '500';
    style.lineHeight = '1.3';
    style.letterSpacing = '0.2px';
    style.opacity = '0';
    style.transform = 'translateY(10px)';
    style.transition = 'opacity 220ms ease, transform 220ms ease';
    style.visibility = 'hidden';

    parent.appendChild(el);
    return el;
  }

  function showToast(message, durationMs) {
    try {
      if (!message || !isToastEnabled()) {
        return false;
      }

      var el = ensureToastElement();
      if (!el) {
        return false;
      }

      var duration = typeof durationMs === 'number' && isFinite(durationMs) && durationMs > 0
        ? durationMs
        : DEFAULT_DURATION_MS;

      if (hideTimer !== null) {
        clearTimeout(hideTimer);
        hideTimer = null;
      }

      el.textContent = String(message);
      el.style.visibility = 'visible';
      // Trigger style flush on next frame when available for smooth fade-in
      var reveal = function () {
        el.style.opacity = '1';
        el.style.transform = 'translateY(0)';
      };
      if (typeof root.requestAnimationFrame === 'function') {
        root.requestAnimationFrame(reveal);
      } else {
        reveal();
      }

      hideTimer = setTimeout(function () {
        el.style.opacity = '0';
        el.style.transform = 'translateY(10px)';
        hideTimer = setTimeout(function () {
          if (el.style.opacity === '0') {
            el.style.visibility = 'hidden';
          }
          hideTimer = null;
        }, 250);
      }, duration);

      return true;
    } catch (_) {
      return false;
    }
  }

  root.__showBlockAdsToast = showToast;
  ns.showToast = showToast;
})(typeof window !== 'undefined' ? window : globalThis);
