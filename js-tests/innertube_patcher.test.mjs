import { describe, it } from 'node:test';
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import vm from 'node:vm';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const JS_DIR = path.resolve(__dirname, '../app/src/main/assets/js');

function loadScripts(names, extraGlobals = {}) {
  const windowObj = {
    location: { href: 'https://www.youtube.com/tv#/' },
    addEventListener: () => {},
    ...extraGlobals
  };
  windowObj.window = windowObj;
  windowObj.globalThis = windowObj;

  const context = vm.createContext({
    ...windowObj,
    JSON: vm.runInNewContext('JSON'),
    Response: globalThis.Response,
    Headers: globalThis.Headers,
    setTimeout: () => 0,
    clearTimeout: () => {},
    setInterval: () => 0,
    clearInterval: () => {},
    console
  });
  context.window = context;
  context.globalThis = context;

  for (const name of names) {
    const src = fs.readFileSync(path.join(JS_DIR, name), 'utf8');
    vm.runInContext(src, context, { filename: name });
  }
  return context;
}

describe('config_bridge.js', () => {
  it('initializes defaults and reads AndroidBridge.getConfigJson()', () => {
    const ctx = loadScripts(['config_bridge.js'], {
      AndroidBridge: {
        getConfigJson: () => JSON.stringify({
          adBlockEnabled: false,
          sponsorBlockEnabled: true,
          toastEnabled: false,
          sbCategories: ['sponsor', 'intro']
        }),
        logDebug: () => {}
      }
    });

    assert.equal(ctx.__blockAdsTvConfig.adBlockEnabled, false);
    assert.equal(ctx.__blockAdsTvConfig.sponsorBlockEnabled, true);
    assert.equal(ctx.__blockAdsTvConfig.toastEnabled, false);
    assert.deepEqual(Array.from(ctx.__blockAdsTvConfig.sbCategories), ['sponsor', 'intro']);
  });

  it('notifies listeners when window.__applyBlockAdsConfig is called', () => {
    const ctx = loadScripts(['config_bridge.js']);
    let notified = null;
    ctx.__blockAdsTv.onConfigChange((cfg) => {
      notified = cfg;
    });

    ctx.__applyBlockAdsConfig({ adBlockEnabled: false, toastEnabled: true });
    assert.ok(notified);
    assert.equal(notified.adBlockEnabled, false);
    assert.equal(ctx.__blockAdsTvConfig.adBlockEnabled, false);
  });
});

describe('innertube_patcher.js', () => {
  it('strips player ad keys while preserving videoDetails and streamingData', () => {
    const ctx = loadScripts(['config_bridge.js', 'innertube_patcher.js']);
    const payload = {
      videoDetails: { videoId: 'dQw4w9WgXcQ', title: 'Test Video' },
      streamingData: { formats: [{ itag: 18 }] },
      adPlacements: [{ adPlacementRenderer: {} }],
      playerAds: [{ playerLegacyDesktopWatchAdsRenderer: {} }],
      adSlots: [{ adSlotRenderer: {} }],
      adBreakParams: 'abc123',
      adBreakHeartbeatParams: 'xyz789'
    };

    const cleaned = ctx.__blockAdsTv.stripAds(payload, '/youtubei/v1/player');
    assert.equal('adPlacements' in cleaned, false);
    assert.equal('playerAds' in cleaned, false);
    assert.equal('adSlots' in cleaned, false);
    assert.equal('adBreakParams' in cleaned, false);
    assert.equal('adBreakHeartbeatParams' in cleaned, false);
    assert.equal(cleaned.videoDetails.videoId, 'dQw4w9WgXcQ');
    assert.equal(cleaned.streamingData.formats.length, 1);
  });

  it('strips feed and search ad renderers while keeping organic videoRenderer items intact', () => {
    const ctx = loadScripts(['config_bridge.js', 'innertube_patcher.js']);
    const feed = {
      contents: [
        { adSlotRenderer: { id: 'ad1' } },
        { videoRenderer: { videoId: 'organic1', title: 'Organic 1' } },
        { promotedSparklesWebRenderer: { id: 'ad2' } },
        { promotedSparklesTextSearchRenderer: { id: 'ad3' } },
        { displayAdRenderer: { id: 'ad4' } },
        { statementBannerRenderer: { id: 'ad5' } },
        { actionCompanionAdRenderer: { id: 'ad6' } },
        { inFeedAdLayoutRenderer: { id: 'ad7' } },
        { bannerPromoRenderer: { id: 'ad8' } },
        { primetimePromoRenderer: { id: 'ad9' } },
        { richItemRenderer: { content: { adSlotRenderer: { id: 'nestedAd' } } } },
        { videoRenderer: { videoId: 'organic2', title: 'Organic 2' } }
      ]
    };

    const cleaned = ctx.__blockAdsTv.stripAds(feed, '/youtubei/v1/browse');
    assert.equal(cleaned.contents.length, 2);
    assert.equal(cleaned.contents[0].videoRenderer.videoId, 'organic1');
    assert.equal(cleaned.contents[1].videoRenderer.videoId, 'organic2');
  });

  it('strips Premium upsell/nag/survey renderers and preserves them when adBlockEnabled is false', () => {
    const ctx = loadScripts(['config_bridge.js', 'innertube_patcher.js']);
    const makePayload = () => ({
      contents: [
        { mealbarPromoRenderer: { id: 'upsell1' } },
        { upsellDialogRenderer: { id: 'upsell2' } },
        { surveyTriggerRenderer: { id: 'survey1' } },
        { videoRenderer: { videoId: 'organicKeep', title: 'Keep Me' } }
      ],
      onResponseReceivedActions: [
        { openPopupAction: { popup: { mealbarPromoRenderer: { id: 'popupUpsell' } } } }
      ]
    });

    const raw = JSON.stringify(makePayload());
    assert.equal(ctx.__blockAdsTv.containsAdKeyword(raw), true);

    const cleaned = ctx.__blockAdsTv.stripAds(makePayload(), '/youtubei/v1/browse');
    assert.equal(cleaned.contents.length, 1);
    assert.equal(cleaned.contents[0].videoRenderer.videoId, 'organicKeep');
    assert.equal('mealbarPromoRenderer' in cleaned.onResponseReceivedActions[0].openPopupAction.popup, false);

    ctx.__applyBlockAdsConfig({ adBlockEnabled: false });
    const untouched = ctx.__blockAdsTv.stripAds(makePayload(), '/youtubei/v1/browse');
    assert.equal(untouched.contents.length, 4);
    assert.equal('mealbarPromoRenderer' in untouched.onResponseReceivedActions[0].openPopupAction.popup, true);
  });

  it('fast-path leaves non-ad JSON untouched', () => {
    const ctx = loadScripts(['config_bridge.js', 'innertube_patcher.js']);
    const raw = JSON.stringify({
      videoDetails: { videoId: 'abc123', title: 'Clean Video' },
      items: [1, 2, 3]
    });

    assert.equal(ctx.__blockAdsTv.containsAdKeyword(raw), false);
    const parsed = ctx.JSON.parse(raw);
    assert.deepEqual(JSON.parse(JSON.stringify(parsed)), {
      videoDetails: { videoId: 'abc123', title: 'Clean Video' },
      items: [1, 2, 3]
    });
  });

  it('leaves payloads untouched when adBlockEnabled is false', () => {
    const ctx = loadScripts(['config_bridge.js', 'innertube_patcher.js']);
    ctx.__applyBlockAdsConfig({ adBlockEnabled: false });

    const payload = {
      adPlacements: [{ id: 'keep-me' }],
      playerAds: [{ id: 'keep-me-2' }],
      contents: [{ adSlotRenderer: { id: 'keep-ad' } }]
    };

    const result = ctx.__blockAdsTv.stripAds(payload, '/youtubei/v1/player');
    assert.equal(result.adPlacements.length, 1);
    assert.equal(result.playerAds.length, 1);
    assert.equal(result.contents.length, 1);
  });

  it('safely handles null, undefined, primitives, and circular objects', () => {
    const ctx = loadScripts(['config_bridge.js', 'innertube_patcher.js']);
    assert.equal(ctx.__blockAdsTv.stripAds(null), null);
    assert.equal(ctx.__blockAdsTv.stripAds(undefined), undefined);
    assert.equal(ctx.__blockAdsTv.stripAds('string'), 'string');
    assert.equal(ctx.__blockAdsTv.stripAds(42), 42);

    const circular = { videoDetails: { videoId: 'loop1' }, adSlots: [1] };
    circular.self = circular;
    const cleaned = ctx.__blockAdsTv.stripAds(circular, '/youtubei/v1/player');
    assert.equal('adSlots' in cleaned, false);
    assert.equal(cleaned.self, cleaned);
    assert.equal(cleaned.videoDetails.videoId, 'loop1');
  });

  it('hooks JSON.parse and strips ad keys automatically', () => {
    const ctx = loadScripts(['config_bridge.js', 'innertube_patcher.js']);
    const raw = JSON.stringify({
      videoDetails: { videoId: 'parse123' },
      adPlacements: [{ id: 'p1' }],
      adBreakParams: 'drop-me'
    });

    const result = ctx.JSON.parse(raw);
    assert.equal(result.videoDetails.videoId, 'parse123');
    assert.equal('adPlacements' in result, false);
    assert.equal('adBreakParams' in result, false);
  });

  it('hooks window.fetch for InnerTube endpoints and strips ad payloads', async () => {
    const mockPlayerBody = JSON.stringify({
      videoDetails: { videoId: 'fetchVid123' },
      adPlacements: [{ adPlacementRenderer: {} }],
      playerAds: [{ id: 'ad' }],
      streamingData: { formats: [{ itag: 22 }] }
    });

    let capturedVideoId = null;
    const ctx = loadScripts(['config_bridge.js', 'innertube_patcher.js'], {
      fetch: async () => new Response(mockPlayerBody, {
        status: 200,
        headers: { 'content-type': 'application/json; charset=UTF-8' }
      })
    });
    ctx.__blockAdsTv.onPlayerResponse = (id) => {
      capturedVideoId = id;
    };

    const res = await ctx.fetch('https://www.youtube.com/youtubei/v1/player?prettyPrint=false');
    const json = await res.json();

    assert.equal(capturedVideoId, 'fetchVid123');
    assert.equal('adPlacements' in json, false);
    assert.equal('playerAds' in json, false);
    assert.equal(json.streamingData.formats.length, 1);
  });

  it('is idempotent when loaded twice (does not double-hook JSON.parse or fetch)', () => {
    const origFetch = async () => new Response('{}');
    const ctx = loadScripts(['config_bridge.js', 'innertube_patcher.js'], {
      fetch: origFetch
    });
    const firstParse = ctx.JSON.parse;
    const firstFetch = ctx.fetch;

    const patcherSrc = fs.readFileSync(path.join(JS_DIR, 'innertube_patcher.js'), 'utf8');
    vm.runInContext(patcherSrc, ctx, { filename: 'innertube_patcher.js' });

    assert.equal(ctx.JSON.parse, firstParse);
    assert.equal(ctx.fetch, firstFetch);
  });
});

describe('sponsorblock.js', () => {
  it('extracts videoId from watch URLs and TV hash URLs', () => {
    const ctx = loadScripts(['config_bridge.js', 'sponsorblock.js']);
    const sb = ctx.__blockAdsTv.sponsorBlock;

    assert.equal(sb.extractVideoIdFromUrl('https://www.youtube.com/watch?v=dQw4w9WgXcQ'), 'dQw4w9WgXcQ');
    assert.equal(sb.extractVideoIdFromUrl('https://www.youtube.com/tv#/watch?v=abc_123-XYZ&t=10'), 'abc_123-XYZ');
    assert.equal(sb.extractVideoIdFromUrl('https://www.youtube.com/tv#/'), null);
  });

  it('matches active segment respecting enabled categories, end margin, and skip deduplication', () => {
    const ctx = loadScripts(['config_bridge.js', 'sponsorblock.js']);
    const sb = ctx.__blockAdsTv.sponsorBlock;

    const segments = [
      { startTime: 10, endTime: 25, category: 'sponsor', actionType: 'skip' },
      { startTime: 40, endTime: 50, category: 'intro', actionType: 'skip' },
      { startTime: 60, endTime: 70, category: 'outro', actionType: 'mute' }
    ];

    const skipped = {};
    // Before segment
    assert.equal(sb.findSkipSegment(segments, 5, ['sponsor'], skipped), null);

    // Inside sponsor segment
    const hit1 = sb.findSkipSegment(segments, 12.5, ['sponsor'], skipped);
    assert.ok(hit1);
    assert.equal(hit1.segment.endTime, 25);
    assert.equal(hit1.label, 'Đã bỏ qua đoạn tài trợ');

    // Mark skipped — must not re-trigger
    skipped[hit1.key] = true;
    assert.equal(sb.findSkipSegment(segments, 15, ['sponsor'], skipped), null);

    // Within 0.3s of endTime — must not trigger
    assert.equal(sb.findSkipSegment(segments, 49.8, ['intro'], skipped), null);

    // Disabled category — must not trigger
    assert.equal(sb.findSkipSegment(segments, 42, ['sponsor'], skipped), null);

    // Non-skip actionType — must not trigger
    assert.equal(sb.findSkipSegment(segments, 65, ['outro'], skipped), null);
  });

  it('re-fetches segments when SponsorBlock is toggled ON or sbCategories changes mid-video', () => {
    const requested = [];
    const ctx = loadScripts(['config_bridge.js', 'sponsorblock.js'], {
      AndroidBridge: {
        getConfigJson: () => JSON.stringify({
          adBlockEnabled: true,
          sponsorBlockEnabled: false,
          toastEnabled: true,
          sbCategories: ['sponsor']
        }),
        fetchSponsorSegments: (id) => requested.push(id),
        logDebug: () => {}
      }
    });

    const sb = ctx.__blockAdsTv.sponsorBlock;
    sb.setCurrentVideoId('vid12345678');
    assert.equal(requested.length, 0);

    // Toggle SponsorBlock ON -> must fetch
    ctx.__applyBlockAdsConfig({ sponsorBlockEnabled: true, sbCategories: ['sponsor'] });
    assert.deepEqual(requested, ['vid12345678']);

    // Same categories again -> must NOT re-fetch
    ctx.__applyBlockAdsConfig({ sponsorBlockEnabled: true, sbCategories: ['sponsor'] });
    assert.deepEqual(requested, ['vid12345678']);

    // Empty categories -> clears dedup map, does NOT fetch yet
    ctx.__applyBlockAdsConfig({ sponsorBlockEnabled: true, sbCategories: [] });
    assert.deepEqual(requested, ['vid12345678']);

    // New categories enabled -> must re-fetch
    ctx.__applyBlockAdsConfig({ sponsorBlockEnabled: true, sbCategories: ['sponsor', 'intro'] });
    assert.deepEqual(requested, ['vid12345678', 'vid12345678']);
  });
});
