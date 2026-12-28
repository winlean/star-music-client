import { expect, test } from '@playwright/test';
import { cloudUi, origin, tap } from './cloud-ui.mjs';

test.use({ locale: 'zh-CN' });

test('Chinese Web onboarding keeps privacy consent without mobile permissions', async ({ page }, info) => {
  const { button, capture } = await cloudUi(page, info);
  await page.goto(origin);
  const policy = button(/感谢使用Star Music.*隐私政策/);
  const consent = button(/^已阅读并同意/);
  await expect(policy).toBeVisible();
  await expect(consent).toBeInViewport({ ratio: 0.9 });
  await expect(page.getByText(/读取设备存储|弹出通知|申请以下权限/)).toHaveCount(0);
  await capture('Chinese Web onboarding');
  await tap(consent);
  await expect(policy).toHaveCount(0);
  await expect(button('专辑')).toBeVisible();
  await page.reload();
  await expect(button('专辑')).toBeVisible();
  await expect(consent).toHaveCount(0);
});
