import { test, expect } from '@playwright/test';

test('A kezdőlapon megjelenik a regisztrációs gomb', async ({ page }) => {
	await page.goto('/');
	await expect(page).toHaveTitle('CityScape');
	await expect(page.getByRole('button', { name: 'Regisztráció' })).toBeVisible();
});
