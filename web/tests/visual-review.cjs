// Optional real-browser visual regression. No server, deployment, or snapshot writes.
// PLAYWRIGHT_MODULE=/absolute/path/to/playwright node web/tests/visual-review.cjs
const fs = require('node:fs');
const crypto = require('node:crypto');
const path = require('node:path');
const assert = require('node:assert/strict');
const { pathToFileURL } = require('node:url');
const { chromium } = require(process.env.PLAYWRIGHT_MODULE || 'playwright');
(async () => {
  const root = path.resolve(__dirname, '..');
  const workspaceRoot = path.resolve(root, '..');
  const artifacts = path.resolve(root, '../dist/ui-feedback');
  fs.mkdirSync(artifacts, { recursive: true });
  const snapshot = JSON.parse(fs.readFileSync(process.env.REVIEW_SNAPSHOT || path.join(root, 'leaderboards.json'), 'utf8'));
  if (!snapshot.hardware && process.env.REVIEW_USE_HARDWARE_FIXTURE === '1') {
    const { hardwareFixture } = await import(pathToFileURL(path.join(__dirname, 'hardware-fixture.mjs')).href);
    snapshot.hardware = hardwareFixture();
  }
  const snapshotBody = JSON.stringify(snapshot);
  const snapshotSha256 = crypto.createHash('sha256').update(snapshotBody).digest('hex');
    const browser = await chromium.launch({
      headless: true,
      executablePath: process.env.PLAYWRIGHT_EXECUTABLE || undefined,
    });
  try {
    const page = await browser.newPage({viewport:{width:1440,height:1000}});
    const errors = [];
    page.on('pageerror', e => errors.push(e.message));
    await page.route('**/*', async route => {
      const requestUrl = new URL(route.request().url());
      const relative = requestUrl.pathname.replace(/^\//, '') || 'index.html';
      const snapshotHashes = new Set(['', 'leaderboards.json', 'leaderboards.json.sha256']);
      const allowSnapshotFile = requestUrl.hostname === 'rankboard.test' && snapshotHashes.has(relative);
      const allowPageAsset = requestUrl.hostname === 'rankboard.test' && /\.(?:mjs|js|css|html)$/.test(relative);
      const target = allowSnapshotFile || allowPageAsset
        ? path.resolve(relative === 'leaderboards.json' || relative === 'leaderboards.json.sha256'
          ? workspaceRoot
          : root, relative)
        : '';
      if (!target || !target.startsWith(workspaceRoot + path.sep)) {
        return route.fulfill({status:404,body:''});
      }
      if (!allowSnapshotFile && !fs.existsSync(target)) {
        return route.fulfill({status:404,body:''});
      }
      const contentType = relative.endsWith('.json') ? 'application/json' : /\.(mjs|js)$/.test(relative) ? 'text/javascript' : relative.endsWith('.css') ? 'text/css' : 'text/html';
      await route.fulfill({
        contentType,
        body: relative === 'leaderboards.json'
          ? snapshotBody
          : relative === 'leaderboards.json.sha256'
            ? `${snapshotSha256}  leaderboards.json\n`
            : fs.readFileSync(target),
      });
    });
    await page.goto('https://rankboard.test/');
    await page.waitForSelector('.board-info', {state:'attached'});
    const firstRow = await page.locator('.data-table tbody tr').first().boundingBox();
    assert.ok(firstRow && firstRow.y < 1000, 'first leaderboard row should be visible in the initial desktop viewport');
    assert.equal(await page.locator('.board-info').getAttribute('open'), null);
    assert.equal(await page.locator('.trust-note').count(), 0);
    assert.equal(await page.locator('.board-info .time-grid').isVisible(), false);
    await page.locator('[data-board-tab="context"]').click();
    await page.locator('.board-info').scrollIntoViewIfNeeded();
    assert.ok((await page.locator('.board-info').boundingBox()).height <= 80, 'closed metadata should remain compact');
    await page.screenshot({path:path.join(artifacts, 'compact-desktop.png')});
    await page.locator('[data-board-panel="context"] .board-info > summary').click();
    assert.equal(await page.locator('[data-board-panel="context"] .board-info .time-grid').isVisible(), true);
    await page.screenshot({path:path.join(artifacts, 'compact-desktop-expanded.png')});
    await page.locator('[data-board-tab="analysis"]').click();
    assert.equal(await page.locator('[data-board-panel="analysis"]').isVisible(), true);
    assert.equal(await page.locator('[data-board-panel="ranking"]').isVisible(), false);
    await page.locator('[data-board-tab="ranking"]').click();
    await page.setViewportSize({width:390,height:844});
    await page.locator('[data-compare]').first().click();
    assert.equal(await page.locator('.compare-tray').isVisible(), true);
    const trayBox = await page.locator('.compare-tray').boundingBox();
    const mobileNavBox = await page.locator('.mobile-nav').boundingBox();
    assert.ok(trayBox && mobileNavBox && trayBox.y + trayBox.height <= mobileNavBox.y + 1, 'compare tray must sit above mobile navigation');
    await page.locator('[data-favorite]').first().click();
    await page.screenshot({path:path.join(artifacts, 'compact-mobile.png')});
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth > innerWidth), false);
    await page.locator('.compare-tray-action').click();
    await page.waitForURL('**/#/compare');
    await page.getByRole('heading', { name: '独立模型对比', exact: true }).waitFor();
    await page.locator('#compare-board').waitFor();
    assert.equal(await page.locator('.board-info .time-grid').isVisible(), false);
    await page.screenshot({path:path.join(artifacts, 'compact-mobile-compare.png')});
    await page.goto('https://rankboard.test/?width=390#/devices');
    await page.getByRole('heading', { name: '移动设备情报台', exact: true }).waitFor();
    const hero = await page.getByRole('heading', { name: '移动设备情报台', exact: true }).boundingBox();
    const topbar = await page.locator('.app-topbar').boundingBox();
    assert.ok(hero && topbar && hero.y >= topbar.y + topbar.height - 1, 'device title must start below sticky topbar');
    for (const width of [1440, 390, 320]) {
      await page.setViewportSize({width, height: width === 1440 ? 1000 : 844});
      await page.goto(`https://rankboard.test/?width=${width}#/devices`);
      await page.evaluate(() => window.scrollTo({top: 0, behavior: 'instant'}));
      await page.getByRole('heading', { name: '移动设备情报台', exact: true }).waitFor();
      const heroTitleBox = await page.getByRole('heading', { name: '移动设备情报台', exact: true }).boundingBox();
      const appHeaderBox = await page.locator('.app-topbar').boundingBox();
      assert.ok(
        heroTitleBox && appHeaderBox && heroTitleBox.y >= appHeaderBox.y + appHeaderBox.height - 1,
        `${width}px device hero title must remain below the sticky header`
      );
      if (await page.locator('.phone-hardware-table').count() === 0) {
        await page.locator('[data-device-section="phones"]').click();
      }
      await page.locator('.phone-hardware-table').waitFor();
      assert.equal(await page.locator('.phone-hardware-table tbody tr:not(.hardware-detail-row)').count(), 8);
      assert.equal(await page.locator('.phone-hardware-table .hardware-link[href^="https://search.jd.com/"]').count(), 8);
      assert.equal(await page.locator('.phone-hardware-table .hardware-link[href^="https://s.taobao.com/"]').count(), 8);
      assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true, `${width}px device page must not overflow`);
      const navSelector = width <= 940 ? '.mobile-nav a' : '.app-sidebar .app-nav a';
      const navFits = await page.locator(navSelector).evaluateAll(nodes =>
        nodes.every(node => {
          const item = node.getBoundingClientRect();
          return item.left >= -1 && item.right <= innerWidth + 1;
        })
      );
      assert.equal(navFits, true, `${width}px navigation links must remain fully visible`);
      await page.screenshot({path:path.join(artifacts, `devices-${width}-phones.png`), fullPage:false});
      await page.locator('.phone-hardware-table .hardware-row-details > summary').first().click();
      assert.equal(await page.locator('.phone-hardware-table .hardware-spec-grid').first().isVisible(), true);
      await page.screenshot({path:path.join(artifacts, `devices-${width}-specs.png`), fullPage:false});
      await page.locator('[data-device-section="chips"]').click();
      await page.locator('.chip-hardware-table').waitFor();
      assert.equal(await page.locator('.chip-hardware-table tbody tr:not(.hardware-detail-row)').count(), 3);
      assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true, `${width}px chip page must not overflow`);
      await page.screenshot({path:path.join(artifacts, `devices-${width}-chips.png`), fullPage:false});
      await page.locator('[data-device-section="upcoming"]').click();
      await page.locator('.upcoming-radar-shell').waitFor();
      await page.evaluate(() => scrollTo(0, 0));
      assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true, `${width}px upcoming page must not overflow`);
      const selectedUpcoming = page.locator('.device-tabs [data-device-section="upcoming"]');
      assert.equal(await selectedUpcoming.evaluate(node => {
        const item = node.getBoundingClientRect(), strip = node.parentElement.getBoundingClientRect();
        return item.left >= strip.left - 1 && item.right <= strip.right + 1;
      }), true, `${width}px selected upcoming tab must stay visible`);
      await page.screenshot({path:path.join(artifacts, `devices-${width}-upcoming.png`), fullPage:false});
      await page.locator('[data-device-section="reviews"]').click();
      await page.locator('.review-hardware-table').waitFor();
      assert.equal(await page.locator('.review-hardware-table tbody tr').count(), 4);
      assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true, `${width}px review page must not overflow`);
      await page.screenshot({path:path.join(artifacts, `devices-${width}-reviews.png`), fullPage:false});
    }
    await page.goto('https://rankboard.test/');
    await page.locator('[data-dimension="coding"]').click();
    for (const slug of ['aider-polyglot', 'evalplus-humaneval-plus', 'evalplus-mbpp-plus']) {
      if (!snapshot.boards.some(x => x.slug === slug)) continue;
      await page.locator(`[data-board="${slug}"]`).click();
      assert.ok(await page.locator('.data-table tbody tr').count() > 0);
      assert.equal(await page.locator('[data-board].active').evaluate(node => {
        const item = node.getBoundingClientRect(), strip = node.parentElement.getBoundingClientRect();
        return item.left >= strip.left - 1 && item.right <= strip.right + 1;
      }), true, 'selected board chip must be visible');
      await page.screenshot({path:path.join(artifacts, `${slug}-mobile.png`)});
    }
    await page.setViewportSize({width:768,height:844});
    await page.goto('https://rankboard.test/');
    await page.locator('.data-table tbody tr').first().waitFor();
    assert.ok(await page.locator('.data-table tbody tr').count() > 0);
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true, '768px page must not overflow');
    await page.locator('[data-board-tab="context"]').click();
    await page.locator('.board-info').scrollIntoViewIfNeeded();
    await page.screenshot({path:path.join(artifacts, 'board-context-768.png')});
    await page.setViewportSize({width:390,height:844});
    await page.goto('https://rankboard.test/');
    await page.locator('.data-table tbody tr').first().waitFor();
    assert.ok(await page.locator('.data-table tbody tr').count() > 0);
    assert.equal(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth), true, '390px cards must not overflow the page');
    await page.setViewportSize({width:390,height:844});
    await page.goto('https://rankboard.test/');
    await page.keyboard.press('Control+K');
    await page.locator('#search-overlay').waitFor({state:'visible'});
    await page.locator('#global-search-input').fill('GPT-6.2');
    assert.ok(await page.locator('[data-search-model]').count() > 0);
    await page.screenshot({path:path.join(artifacts, 'global-search-mobile.png')});
    await page.keyboard.press('Escape');
    assert.equal(await page.locator('#search-overlay').isVisible(), false);
    for (const route of ['select', 'trends', 'sources', 'compare']) {
      await page.goto(`https://rankboard.test/?width=390#/${route}`);
      await page.locator('.view-header h1').waitFor();
      assert.equal(await page.evaluate(() => {
        const header = document.querySelector('.view-header').getBoundingClientRect();
        const title = document.querySelector('.view-header h1').getBoundingClientRect();
        return Math.abs(title.left - header.left) <= 2
          && document.documentElement.scrollWidth <= innerWidth;
      }), true, `${route} mobile heading and page width must stay aligned`);
    }
    assert.deepEqual(errors, []);
    console.log('PASS browser: discovery tabs, global search, width-390 compare tray, and 1440/390/320px devices; screenshots in dist/ui-feedback');
  } finally { await browser.close(); }
})().catch(e => { console.error(e); process.exitCode = 1; });
