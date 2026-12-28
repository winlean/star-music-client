import { expect, test } from '@playwright/test';
import { spawn } from 'node:child_process';
import { once } from 'node:events';
import { resolve } from 'node:path';
import { cloudUi, root, tap } from './cloud-ui.mjs';
import { testLink } from './transfer-cut.mjs';

async function androidDeviceTests() {
  const link = await testLink({ android: true });
  try {
    const child = spawn('bash', ['.github/scripts/android-device-tests.sh'], {
      cwd: root,
      env: { ...process.env, STAR_WEB_SYNC: 'true', STAR_TEST_PROXY_PORT: String(link.port) },
      stdio: 'inherit',
    });
    const [code, signal] = await once(child, 'exit');
    expect(code, `Android tests terminated with ${signal ?? code}`).toBe(0);
  } finally {
    link.close();
  }
}

test('Web and Android synchronize the same private cloud library', async ({ page }, info) => {
  const failures = [];
  page.on('pageerror', error => failures.push(error.message));
  page.on('response', response => {
    const path = new URL(response.url()).pathname;
    if (path.startsWith('/api/') && response.status() >= 400) {
      failures.push(`${response.request().method()} ${path} ${response.status()}`);
    }
  });
  const { button, song, capture, response, account, login, library, sync, start, upload } = await cloudUi(page, info);

  await test.step('Sign in and upload CloudWeb from the browser', async () => {
    await start('a@example.test');
    await sync([]);
    const [uploaded] = await Promise.all([
      response('POST', '/api/v1/media/upload'),
      upload(resolve(root, 'e2e/CloudWeb.flac')),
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
    await expect(button('Albums')).toHaveCount(0);
    await tap(button('Cancel'));
    await expect(button('Delete from server')).toHaveCount(0);
    await tap(button('Delete'));
    const [deleted] = await Promise.all([
      response('DELETE', '/api/v1/tracks/' + beta.id),
      tap(button('Delete from server')),
    ]);
    expect(deleted.status()).toBe(204);
    await expect(button('Delete from server')).toHaveCount(0);
    await expect(song('CloudBeta')).toHaveCount(0);
    await expect(song('CloudAlpha')).toBeVisible();
    await expect(button('Albums')).toBeVisible();
    await capture('Web immediately after deletion');
    await account();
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
