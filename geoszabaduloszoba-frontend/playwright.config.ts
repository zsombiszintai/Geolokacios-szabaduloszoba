import { defineConfig } from '@playwright/test';

const baseURL = 'http://localhost:5173';

export default defineConfig({
	testDir: './tests',
	reporter: [['list'], ['html', { open: 'never' }]],
	use: { baseURL, trace: 'retain-on-failure' },
	webServer: {
		command: 'npm run dev -- --port 5173 --strictPort',
		url: baseURL,
		reuseExistingServer: !process.env.CI
	}
});
