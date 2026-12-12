import { test, expect } from '@playwright/test';

test.use({
	viewport: { width: 390, height: 844 },
	geolocation: { latitude: 47.4979, longitude: 19.0402 },
	permissions: ['geolocation'],
	trace: 'off',
	screenshot: 'off',
	video: 'off'
});

test.skip(process.env.CITYSCAPE_LIVE !== '1', 'Csak az éles oldalon fut.');

test('Bejelentkezés, térkép megnyitása és visszalépés', async ({ page }) => {
	test.setTimeout(60000);
	await page.goto('/', { waitUntil: 'domcontentloaded' });
	await page.getByRole('button', { name: 'Bejelentkezés' }).last().click();
	await page.waitForURL('https://auth.zsomborszintai.com/realms/cityscape-realm/**');
	const form = page.locator('#kc-form-login');
	await expect(form).toBeVisible();
	const password = process.env.CITYSCAPE_PASSWORD;
	test.skip(!password, 'A belépéshez indítsd a run-map.ps1 fájlt.');
	await form.locator('#username').fill(process.env.CITYSCAPE_USER || 'zsombiszintai');
	await form.locator('#password').fill(password!);
	await form.locator('#kc-login').click();

	const dashboard = /^https:\/\/zsomborszintai\.com\/dashboard([?#].*)?$/;
	await expect(page).toHaveURL(dashboard, { timeout: 15000 });
	const openMap = page.getByRole('button', { name: /Fedezz fel kalandokat|Teljes nézet/i });
	await openMap.click();
	await expect(page).toHaveURL('https://zsomborszintai.com/map');
	await expect(page.locator('.leaflet-container')).toBeVisible({ timeout: 15000 });
	await page.goBack();
	await expect(page).toHaveURL(dashboard);
	await expect(openMap).toBeVisible();
});
