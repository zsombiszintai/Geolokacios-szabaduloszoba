import { defineConfig } from '@playwright/test';

const live = process.env.CITYSCAPE_LIVE === '1';
const baseURL = live ? 'https://zsomborszintai.com' : 'http://localhost:5173';

export default defineConfig({
	testDir: './tests',
	reporter: [['list'], ['html', { open: 'never' }]],
	use: { baseURL, trace: live ? 'off' : 'retain-on-failure' },
	webServer: live ? undefined : {
		command: 'npm run dev -- --port 5173 --strictPort',
		url: baseURL,
		reuseExistingServer: !process.env.CI
	}
});
