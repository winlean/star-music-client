import { expect } from '@playwright/test';
import { dirname, resolve, sep } from 'node:path';
import { fileURLToPath } from 'node:url';

export const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const dist = resolve(root, 'app-wasm/build/dist/wasmJs/productionExecutable');
export const origin = 'http://127.0.0.1:18081';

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
export async function tap(control) {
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

export async function cloudUi(page, info) {
  await serveWeb(page.context());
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
    return result;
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

  async function start(email) {
    await page.goto(origin);
    const consent = button(/I have read and agree/);
    await expect(consent).toBeVisible();
    await expect(page.getByText(/please read our Privacy policy/)).toBeVisible();
    await expect(page.getByText(/following permissions|Read device storage|Show notifications/)).toHaveCount(0);
    await tap(consent);
    await expect(consent).toHaveCount(0);
    await account();
    return login(email);
  }

  async function upload(file) {
    const [picker] = await Promise.all([
      page.waitForEvent('filechooser', { timeout: 20_000 }),
      tap(page.locator('#cloud-upload')),
    ]);
    await picker.setFiles(file);
  }

  return { button, song, capture, response, account, login, library, sync, start, upload };
}
