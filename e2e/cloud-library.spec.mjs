import { expect, test } from '@playwright/test';
import { spawn } from 'node:child_process';
import { once } from 'node:events';
import { dirname, resolve, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const dist = resolve(root, 'app-wasm/build/dist/wasmJs/productionExecutable');
const origin = 'http://127.0.0.1:18081';

// Serve the packaged Wasm app on the test server's origin. Only the loopback API
// goes to the network, including the upload body and the browser's Range requests.
async function serveWeb(context) {
  await context.route('**/*', async route => {
    const url = new URL(route.request().url());
    if (url.origin !== origin) return route.abort();
    if (url.pathname.startsWith('/api/')) return route.continue();
    const file = resolve(dist, decodeURIComponent(url.pathname.slice(1)) || 'index.html');
    if (!file.startsWith(dist + sep)) return route.abort();
    await route.fulfill({ path: file });
  });
}

// Compose exposes non-interactive accessibility elements over a canvas. Wait for
// the real control to finish moving, then send a pointer event through the canvas.
async function tap(control) {
  await expect(control).toBeVisible();
  await expect(control).toBeInViewport({ ratio: 0.9 });
  await expect.poll(() => control.evaluate(async element => {
    const rect = () => JSON.stringify(element.getBoundingClientRect());
    const start = rect();
    for (let i = 0; i < 4; i++) await new Promise(requestAnimationFrame);
    return element.isConnected && rect() === start;
  })).toBe(true);
  await control.click({ force: true });
}

async function androidDeviceTests() {
  const child = spawn('bash', ['.github/scripts/android-device-tests.sh'], {
    cwd: root,
    env: { ...process.env, STAR_WEB_SYNC: 'true' },
    stdio: 'inherit',
  });
  const [code, signal] = await once(child, 'exit');
  expect(code, `Android tests terminated with ${signal ?? code}`).toBe(0);
}

test('Web and Android synchronize the same private cloud library', async ({ page, context }, info) => {
  const failures = [];
  page.on('pageerror', error => failures.push(error.message));
  page.on('response', response => {
    const path = new URL(response.url()).pathname;
    if (path.startsWith('/api/') && response.status() >= 400) {
      failures.push(`${response.request().method()} ${path} ${response.status()}`);
    }
  });
  await serveWeb(context);
  const button = name => page.getByRole('button', { name, exact: typeof name === 'string' });
  const song = title => button(new RegExp('^' + title + ' Cloud '));
  const capture = async name => info.attach(name, { body: await page.screenshot(), contentType: 'image/png' });
  const response = (method, path) => page.waitForResponse(r =>
    r.request().method() === method && new URL(r.url()).pathname === path, { timeout: 25_000 });

  async function account() {
    await tap(page.locator('#nav-settings'));
    await tap(button(/^Account Account information/));
    await expect(page.locator('#account-list')).toBeVisible();
  }

  async function login(email) {
    const fields = page.getByRole('textbox');
    await expect(fields).toHaveCount(2);
    await tap(fields.first());
    await page.keyboard.press('ControlOrMeta+a');
    await page.keyboard.type(email);
    await tap(fields.nth(1));
    await page.keyboard.type('MusicUiTest!2026');
    const [result] = await Promise.all([
      response('POST', '/api/v1/auth/login'),
      tap(page.locator('#account-login')),
    ]);
    expect(result.status()).toBe(200);
    await expect(page.getByText(email, { exact: true })).toBeVisible();
    await expect(page.getByText('Current plan: Free', { exact: true })).toBeVisible();
  }

  async function library() {
    await tap(button('Back'));
    await expect(page.locator('#account-list')).toHaveCount(0);
    await tap(page.locator('#nav-library'));
    await expect(button('Albums')).toBeVisible();
  }

  async function sync(expected) {
    const [result] = await Promise.all([
      response('GET', '/api/v1/tracks'),
      tap(button('Sync cloud library')),
    ]);
    expect(result.status()).toBe(200);
    const { tracks } = await result.json();
    expect(tracks.map(track => track.title).sort()).toEqual(expected);
    await expect(page.getByText('Cloud library is up to date', { exact: true })).toBeVisible();
    return tracks;
  }

  await test.step('Sign in and upload CloudWeb from the browser', async () => {
    await page.goto(origin);
    const consent = button(/I have read and agree/);
    await tap(consent);
    await expect(consent).toHaveCount(0);
    await account();
    await login('a@example.test');
    await sync([]);
    const [picker] = await Promise.all([
      page.waitForEvent('filechooser', { timeout: 20_000 }),
      tap(page.locator('#cloud-upload')),
    ]);
    const [uploaded] = await Promise.all([
      response('POST', '/api/v1/media/upload'),
      picker.setFiles(resolve(root, 'e2e/CloudWeb.flac')),
    ]);
    expect(uploaded.status()).toBe(201);
    await expect(page.getByText('Upload complete')).toBeVisible();
    await library();
    await expect(song('CloudWeb')).toBeVisible();
    await capture('Web upload');
  });

  await test.step('Android reads and deletes CloudWeb, uploads Alpha and Beta and checks account isolation',
    androidDeviceTests);

  let beta;
  await test.step('Refresh the original Web session and play the Android upload', async () => {
    await account();
    const tracks = await sync(['CloudAlpha', 'CloudBeta']);
    beta = tracks.find(track => track.title === 'CloudBeta');
    await library();
    await expect(song('CloudWeb')).toHaveCount(0);
    await expect(song('CloudBeta')).toBeVisible();
    const [stream] = await Promise.all([
      response('GET', '/api/v1/stream'),
      tap(song('CloudAlpha')),
    ]);
    expect(stream.status()).toBe(206);
    await expect.poll(() => page.evaluate(() => globalThis.__smAudio?.currentTime ?? 0)).toBeGreaterThan(0.25);
    const bar = button(/^CloudAlpha Pause Next track$/);
    await tap(bar.getByRole('button', { name: 'Pause', exact: true }));
    await expect.poll(() => page.evaluate(() => globalThis.__smAudio?.paused)).toBe(true);
    await capture('Web playback of Android upload');
  });

  await test.step('Delete Beta from the server and check the remaining cloud track', async () => {
    await tap(song('CloudBeta').locator('#song-menu'));
    await tap(button('Delete'));
    const [deleted] = await Promise.all([
      response('DELETE', '/api/v1/tracks/' + beta.id),
      tap(button('Delete from server')),
    ]);
    expect(deleted.status()).toBe(204);
    // Reopen the app and re-sync the persisted session to check deletion beyond the local index.
    await page.reload();
    await expect(button('Albums')).toBeVisible();
    await account();
    await expect(page.locator('#account-logout')).toBeVisible();
    await sync(['CloudAlpha']);
    await library();
    await expect(song('CloudAlpha')).toBeVisible();
    await expect(song('CloudBeta')).toHaveCount(0);
    await capture('Web after deletion and reload');
  });

  await test.step('Switch to B and verify that the library and player are empty', async () => {
    await account();
    await tap(page.locator('#account-logout'));
    await login('b@example.test');
    await sync([]);
    await library();
    await expect(page.getByText('No songs in your library')).toBeVisible();
    await expect(song('CloudAlpha')).toHaveCount(0);
    await expect(page.getByText('No song is playing')).toBeVisible();
    await capture('Account B');
    expect(failures).toEqual([]);
  });
});
