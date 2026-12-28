import { defineConfig } from '@playwright/test';

export default defineConfig({
  testMatch: 'cloud-library.spec.mjs',
  workers: 1,
  // The same browser stays signed in while the emulator runs its Gradle suites.
  timeout: 30 * 60_000,
  expect: { timeout: 20_000 },
  reporter: [['list'], ['html', { open: 'never' }], ['junit', { outputFile: 'test-results/web.xml' }]],
  use: {
    browserName: 'chromium',
    locale: 'en-US',
    viewport: { width: 430, height: 1024 },
    actionTimeout: 20_000,
    navigationTimeout: 45_000,
    serviceWorkers: 'block',
    screenshot: 'only-on-failure',
    launchOptions: { args: ['--force-renderer-accessibility=complete', '--enable-unsafe-swiftshader'] },
  },
});
