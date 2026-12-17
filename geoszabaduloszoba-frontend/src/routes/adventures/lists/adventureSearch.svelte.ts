import { auth } from '$lib/auth.svelte';

export function createAdventureSearch(getQuery: () => string) {
	let results = $state<any[]>([]);
	let searching = $state(false);

	$effect(() => {
		const query = getQuery().trim();
		const token = auth.token;
		results = [];
		searching = false;
		if (query.length < 2 || !token) return;

		const controller = new AbortController();
		const { signal } = controller;
		const timer = setTimeout(async () => {
			searching = true;
			try {
				const params = new URLSearchParams({ q: query, type: 'adventure', lat: '0', lon: '0' });
				const response = await fetch('https://api.zsomborszintai.com/search?' + params, {
					headers: { Authorization: 'Bearer ' + token },
					signal
				});
				if (!response.ok) return;
				const data = await response.json();
				if (!signal.aborted) results = data;
			} catch (error) {
				if (!signal.aborted) console.error('Keresési hiba:', error);
			} finally {
				if (!signal.aborted) searching = false;
			}
		}, 300);

		return () => {
			clearTimeout(timer);
			controller.abort();
		};
	});

	return {
		get results() { return results; },
		get searching() { return searching; }
	};
}
