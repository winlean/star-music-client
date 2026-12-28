import { chromium, expect, test as base } from '@playwright/test';
import { testLink } from './transfer-cut.mjs';
import { cloudUi, origin, tap } from './cloud-ui.mjs';

const test = base.extend({
  link: async ({}, use) => {
    const link = await testLink();
    try { await use(link); } finally { link.close(); }
  },
});

const MiB = 1024 * 1024;
const uploadPath = '/api/v1/media/upload';
const faultUser = 'fault@example.test';
const limitedUser = 'limited@example.test';

// One MiB of tagged, silent 8 kHz mono PCM fills the limited account.
// 65 seconds keeps it visible with the default short-song filter enabled.
function wave() {
  const buffer = Buffer.alloc(MiB);
  const text = (at, value) => buffer.write(value, at, 'ascii');
  const u32 = (at, value) => buffer.writeUInt32LE(value, at);
  text(0, 'RIFF'); u32(4, MiB - 8); text(8, 'WAVEfmt '); u32(16, 16);
  buffer.writeUInt16LE(1, 20); buffer.writeUInt16LE(1, 22);
  u32(24, 8000); u32(28, 16000);
  buffer.writeUInt16LE(2, 32); buffer.writeUInt16LE(16, 34);
  text(36, 'LIST'); u32(40, 22); text(44, 'INFOINAM'); u32(52, 10);
  text(56, 'FaultTest'); text(66, 'data'); u32(70, MiB - 74);
  return { name: 'FaultTest.wav', mimeType: 'audio/wav', buffer };
}

// The observer is independent of the browser's network and survives a browser crash.
async function observe(login) {
  const { accessToken } = await login.json();
  const get = async path => {
    const response = await fetch(origin + '/api/v1/' + path, {
      headers: { authorization: 'Bearer ' + accessToken },
      redirect: 'error', signal: AbortSignal.timeout(5000),
    });
    expect(response.status).toBe(200);
    return response.json();
  };
  return async ({ pendingBytes = 0, usedBytes = 0, titles = [], bytesIn } = {}) => {
    await expect.poll(() => get('me/quota')).toMatchObject({ pendingBytes, usedBytes });
    const { tracks } = await get('tracks');
    expect(tracks.map(t => t.title)).toEqual(titles);
    if (bytesIn !== undefined) {
      const received = async () => (await get('me/usage')).days.reduce((sum, day) => sum + day.bytesIn, 0);
      await expect.poll(received).toBe(bytesIn);
    }
    return tracks;
  };
}

async function network(page) {
  const session = await page.context().newCDPSession(page);
  await session.send('Network.enable');
  return (options = {}) => session.send('Network.emulateNetworkConditions', {
    offline: false, latency: 0, downloadThroughput: -1, uploadThroughput: -1, ...options,
  });
}

async function startSlowUpload(ui, check, change) {
  await check();
  await change({ uploadThroughput: 32 * 1024 });
  await ui.upload(wave());
  await check({ pendingBytes: MiB });
}

async function interruptUpload(link, ui, check, kill) {
  link.hold(uploadPath, 64 * 1024);
  await check();
  await ui.upload(wave());
  await expect.poll(link.bytes).toBe(64 * 1024);
  await check({ pendingBytes: MiB });
  if (kill) await kill();
  else link.cut();
  await check({ bytesIn: 64 * 1024 });
  link.restore();
}

test('Killing Chromium during upload releases the reservation', async ({ link }, info) => {
  // Only terminate the browser we launch for this case, never the Playwright worker browser.
  const server = await chromium.launchServer(info.project.use.launchOptions);
  try {
    const browser = await chromium.connect(server.wsEndpoint());
    const page = await browser.newPage({
      proxy: link.proxy, viewport: info.project.use.viewport, locale: 'en-US', serviceWorkers: 'block',
    });
    const ui = await cloudUi(page, info);
    const check = await observe(await ui.start('crash@example.test'));
    await interruptUpload(link, ui, check, () => server.kill());
  } finally {
    if (server.process().exitCode === null && server.process().signalCode === null) await server.kill();
  }
});

test('Competing browser uploads cannot exceed the last MiB of quota', async ({ page, browser }, info) => {
  const other = await browser.newPage();
  try {
    const first = await cloudUi(page, info);
    const second = await cloudUi(other, info);
    const check = await observe(await first.start(limitedUser));
    await second.start(limitedUser);
    const change = await network(page);
    let uploadStatus;
    page.on('response', response => {
      if (new URL(response.url()).pathname === uploadPath) uploadStatus = response.status();
    });
    await startSlowUpload(first, check, change);
    async function rejectUpload(used, reserved) {
      const [rejected] = await Promise.all([second.response('POST', uploadPath), second.upload(wave())]);
      expect(rejected.status()).toBe(402);
      await expect(other.getByText('Not enough cloud space. Free up space or upgrade your plan.')).toBeVisible();
      await expect(other.getByText(`Cloud storage: ${used} MB / 1 MB`, { exact: true })).toBeVisible();
      await expect(other.getByText(`Remaining 0 MB · reserved ${reserved} MB`, { exact: true })).toBeVisible();
    }
    await rejectUpload(0, 1);
    await check({ pendingBytes: MiB });
    await change();
    await expect.poll(() => uploadStatus).toBe(201);
    await expect(page.getByText('Upload complete')).toBeVisible();
    await rejectUpload(1, 0);
    await check({ usedBytes: MiB, titles: ['FaultTest'], bytesIn: MiB });
    await second.capture('Quota exhausted');
  } finally {
    await other.close();
  }
});

test('Interrupted upload, failed sync and interrupted streaming recover', async ({ browser, link }, info) => {
  const page = await browser.newPage({ proxy: link.proxy });
  const ui = await cloudUi(page, info);
  const errors = [];
  page.on('pageerror', error => errors.push(error.message));
  const check = await observe(await ui.start(faultUser));
  await test.step('Lose connectivity after the server reserves the file', async () => {
    await interruptUpload(link, ui, check);
    await expect(page.getByText('Upload could not be confirmed.', { exact: false })).toBeVisible();
    await ui.sync([]);
    const [accepted] = await Promise.all([ui.response('POST', uploadPath), ui.upload(wave())]);
    expect(accepted.status()).toBe(201);
    await expect(page.getByText('Upload complete')).toBeVisible();
    await check({ usedBytes: MiB, titles: ['FaultTest'], bytesIn: MiB + 64 * 1024 });
  });

  await ui.library();
  await expect(ui.song('FaultTest')).toBeVisible();
  await ui.account();
  for (const failure of ['HTTP 500', 'timeout']) {
    await test.step('Keep the local library after sync ' + failure + ' and retry', async () => {
      const path = origin + '/api/v1/tracks';
      let attempts = 0;
      const fail = route => {
        attempts++;
        return failure === 'timeout' ? route.abort('timedout') :
          route.fulfill({ status: 500, json: { error: 'test failure' } });
      };
      await page.route(path, fail);
      try {
        await tap(ui.button('Sync cloud library'));
        await expect.poll(() => attempts).toBeGreaterThan(0);
        await expect(page.getByText('Cloud library sync failed. Please try again.')).toBeVisible();
        expect(errors).toEqual([]);
        await ui.library();
        await expect(ui.song('FaultTest')).toBeVisible();
      } finally {
        await page.unroute(path, fail);
      }
      await ui.account();
      await ui.sync(['FaultTest']);
    });
  }

  await test.step('Drop an active audio response and replay after reconnection', async () => {
    await ui.library();
    const path = '/api/v1/stream';
    link.hold(path, 512 * 1024);
    const [first] = await Promise.all([ui.response('GET', path), tap(ui.song('FaultTest'))]);
    expect(first.status()).toBe(206);
    const position = () => page.evaluate(() => globalThis.__smAudio?.currentTime ?? 0);
    await expect.poll(position).toBeGreaterThan(0.25);
    await expect.poll(link.bytes).toBe(512 * 1024);
    const dropped = page.waitForEvent('requestfailed', req => req === first.request());
    link.cut();
    await dropped;
    link.restore();
    const [retried] = await Promise.all([ui.response('GET', path), tap(ui.song('FaultTest'))]);
    expect(retried.status()).toBe(206);
    // Confirm fresh playback and buffering past the cut, not just a stale progress value.
    await expect.poll(() => page.evaluate(() => {
      const audio = globalThis.__smAudio;
      return !!audio && !audio.paused && audio.buffered.length > 0 &&
        audio.buffered.end(audio.buffered.length - 1) > 34 && audio.currentTime > 0.5;
    })).toBe(true);
    await ui.capture('Resumed after stream failure');
    await check({ usedBytes: MiB, titles: ['FaultTest'], bytesIn: MiB + 64 * 1024 });
  });
  await test.step('Selecting the same file again creates a separate, fully metered upload', async () => {
    await ui.account();
    const [accepted] = await Promise.all([ui.response('POST', uploadPath), ui.upload(wave())]);
    expect(accepted.status()).toBe(201);
    await expect(page.getByText('Upload complete')).toBeVisible();
    const tracks = await check({
      usedBytes: 2 * MiB, titles: ['FaultTest', 'FaultTest'], bytesIn: 2 * MiB + 64 * 1024,
    });
    expect(tracks[0].id).not.toBe(tracks[1].id);
  });
  expect(errors).toEqual([]);
});
