<script lang="ts">
	import { SearchOutline, CloseOutline, ChevronRightOutline } from 'flowbite-svelte-icons';
	import { auth } from '$lib/auth.svelte';
	import 'leaflet/dist/leaflet.css';
	import { goto } from '$app/navigation';
	import type { Map as LeafletMap } from 'leaflet';
	import { onMount } from 'svelte';

	let mapElement: HTMLElement | undefined = $state(undefined);
	let map: LeafletMap | undefined;
	let userPos = $state<{ lat: number; lon: number } | null>(null);
	let locationLoading = $state(true);
	let locationError = $state('');

	let searchQuery = $state("");
	let searchType = $state("adventure");
	let isExpanded = $state(false);
	const searchHref = $derived(
		'/search?' + new URLSearchParams({ q: searchQuery.trim(), type: searchType }).toString()
	);

	let searchResults = $state<any[]>([]);
	let isSearching = $state(false);
	let searchError = $state('');

	function handleSearch(e?: Event) {
		e?.preventDefault();

		const query = searchQuery.trim();

		if (!query) {
			isExpanded = false;
			return;
		}

		if (searchType === 'list') {
			isExpanded = true;
			return;
		}

		if (searchType === 'user') {
			void goto(`/profile/user/${encodeURIComponent(query)}`);
			return;
		}

		void goto(searchHref);
	}

	async function performSearch(
		query: string,
		type: string,
		token: string,
		position: { lat: number; lon: number } | null,
		signal: AbortSignal
	) {
		try {
			const url = new URL('https://api.zsomborszintai.com/search');

			url.searchParams.set('q', query.trim());
			url.searchParams.set('type', type);

			if (position) {
				url.searchParams.set('lat', String(position.lat));
				url.searchParams.set('lon', String(position.lon));
			}

			const res = await fetch(url, {
				headers: { Authorization: `Bearer ${token}` },
				signal
			});

			if (!res.ok) {
				throw new Error(`A keresés sikertelen (HTTP ${res.status}).`);
			}

			const data = await res.json();

			if (!Array.isArray(data)) {
				throw new Error('A szerver nem találati listát adott vissza.');
			}

			if (!signal.aborted) {
				searchResults = data;
			}
		} catch (error) {
			if (signal.aborted) return;

			searchError = error instanceof Error
				? error.message
				: 'A keresés sikertelen.';

			console.error('Keresési hiba:', error);
		} finally {
			if (!signal.aborted) {
				isSearching = false;
			}
		}
	}

	function handleResultClick(res: any) {
		const resultType = String(res.type || searchType).toUpperCase();

		if (resultType === 'USER') {
			void goto(`/profile/user/${encodeURIComponent(res.title)}`);
			return;
		}

		if (resultType === 'LIST') {
			void goto(`/list/${encodeURIComponent(String(res.id))}`);
			return;
		}

		if (resultType === 'ADVENTURE') {
			const lat = res.lat;
			const lon = res.lon;

			if (
				map &&
				typeof lat === 'number' &&
				typeof lon === 'number' &&
				Number.isFinite(lat) &&
				Number.isFinite(lon)
			) {
				map.setView([lat, lon], 16);
				isExpanded = false;
			} else {
				void goto(`/adventures/${res.id}`);
			}
		}
	}

	function createAdventureIcon(L: typeof import('leaflet')) {
		return L.divIcon({
			className: 'custom-div-icon',
			html: `<div class="text-red-600 drop-shadow-lg scale-125">
                <svg width="32" height="32" viewBox="0 0 24 24" fill="currentColor" stroke="white" stroke-width="1">
                  <path d="M12 2C8.13 2 5 5.13 5 9c0 5.25 7 13 7 13s7-7.75 7-13c0-3.87-3.13-7-7-7zm0 9.5c-1.38 0-2.5-1.12-2.5-2.5s1.12-2.5 2.5-2.5 2.5 1.12 2.5 2.5-1.12 2.5-2.5 2.5z"/>
                </svg>
             </div>`,
			iconSize: [32, 32],
			iconAnchor: [16, 32]
		});
	}

	function createUserIcon(L: typeof import('leaflet')) {
		return L.divIcon({
			className: 'custom-div-icon',
			html: `<div class="relative flex items-center justify-center">
                <div class="absolute w-8 h-8 bg-[#2F5D50]/30 rounded-full animate-ping"></div>
                <div class="w-5 h-5 bg-[#2F5D50] rounded-full border-2 border-white shadow-lg z-10"></div>
             </div>`,
			iconSize: [32, 32],
			iconAnchor: [16, 16]
		});
	}

	async function loadMapData(L: typeof import('leaflet')) {
		if (!mapElement || !userPos || map) return;

		const position = userPos;

		map = L.map(mapElement, { zoomControl: false })
			.setView([position.lat, position.lon], 15);

		L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png', {
			attribution:
				'&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a>'
		}).addTo(map);

		L.marker([position.lat, position.lon], {
			icon: createUserIcon(L)
		}).addTo(map).bindPopup('Itt vagy');

		const currentMap = map;

		try {
			const res = await fetch(`https://api.zsomborszintai.com/api/adventures/map?lat=${userPos.lat}&lon=${userPos.lon}`, {
				headers: { 'Authorization': `Bearer ${auth.token}` }
			});
			if (map !== currentMap) return;

			if (!res.ok) {
				throw new Error(`A kalandok betöltése sikertelen: HTTP ${res.status}`);
			}
			if (res.ok) {
				const adventures = await res.json();
				if (map !== currentMap) return;
				adventures.forEach((adv: any) => {
					if (Number.isFinite(adv.advLat) && Number.isFinite(adv.advLon)) {
						const marker = L.marker([adv.advLat, adv.advLon], { icon: createAdventureIcon(L) })
							.addTo(currentMap);

						marker.bindPopup(`
              <div class="city-popup font-josefin">
                <h3 class="text-lg font-black text-[#2F5D50] mb-1">${adv.title}</h3>
                <div class="stats flex justify-center gap-4 text-xs font-bold text-[#8D7462] mb-4">
                  <span>${adv.distanceInMeters} m</span>
                </div>
                <a href="/adventures/${adv.id}"
                   class="inline-block w-full bg-[#2F5D50] text-white py-3 rounded-xl font-black text-[10px] uppercase tracking-widest text-center no-underline shadow-lg active:scale-95 transition-transform">
                   Megtekintés
                </a>
              </div>
            `, {
							closeButton: false,
							className: 'cityscape-popup'
						});
					}
				});
			}
		} catch (error) {
			if (map !== currentMap) return;

			console.error('Kalandbetöltési hiba:', error);
			locationError = 'A kalandok betöltése sikertelen. Próbáld újra.';
		}
	}

	onMount(() => {
		let disposed = false;

		if (!navigator.geolocation) {
			locationError = 'Ez a böngésző nem támogatja a helymeghatározást.';
			locationLoading = false;
			return;
		}

		navigator.geolocation.getCurrentPosition(
			(position) => {
				if (disposed) return;

				userPos = {
					lat: position.coords.latitude,
					lon: position.coords.longitude
				};

				locationLoading = false;
			},
			(error) => {
				if (disposed) return;

				locationError =
					error.code === 1
						? 'A helyhozzáférés le van tiltva. Engedélyezd a böngésző webhelybeállításaiban, majd töltsd újra az oldalt.'
						: error.code === 2
							? 'A helyzeted nem állapítható meg. Ellenőrizd, hogy a telefon helymeghatározása be van-e kapcsolva.'
							: 'A helymeghatározás túllépte az időkorlátot. Töltsd újra az oldalt, és próbáld meg ismét.';

				locationLoading = false;
			},
			{
				enableHighAccuracy: true,
				timeout: 20000,
				maximumAge: 0
			}
		);

		return () => {
			disposed = true;
		};
	});

	$effect(() => {
		if (!mapElement || !userPos || !auth.token) return;

		let cancelled = false;

		void import('leaflet')
			.then((L) => {
				if (!cancelled) return loadMapData(L);
			})
			.catch((error) => {
				if (!cancelled) {
					console.error('Térkép inicializálási hiba:', error);
					locationError = 'A térkép betöltése sikertelen.';
				}
			});

		return () => {
			cancelled = true;
			map?.remove();
			map = undefined;
		};
	});

	$effect(() => {
		const query = searchQuery.trim();
		const type = searchType;
		const position = userPos;
		const token = auth.token;

		searchResults = [];
		searchError = '';
		isSearching = false;

		if (query.length < 2) return;

		if (!token) {
			searchError = 'A kereséshez jelentkezz be.';
			return;
		}

		const controller = new AbortController();
		isSearching = true;

		const timer = setTimeout(() => {
			void performSearch(
				query,
				type,
				token,
				position,
				controller.signal
			);
		}, 300);

		return () => {
			clearTimeout(timer);
			controller.abort();
		};
	});
</script>

<div class="fixed inset-0 w-full h-full flex flex-col overflow-hidden bg-[#F5F2EA]">

	<section class="absolute top-14 sm:top-20 left-0 right-0 px-4 sm:px-6 z-[1100] pointer-events-none">
		<form
			onsubmit={handleSearch}
			class="max-w-lg mx-auto w-full pointer-events-auto bg-white/80 rounded-xl border-b-4 border-[#2F5D50]/20 transition-all duration-300 ease-in-out flex flex-col max-h-[min(500px,calc(100dvh-7rem))] overflow-hidden focus-within:border-[#2F5D50]"
			style="height: {isExpanded ? 'auto' : 'calc(3rem + 4px)'}; "
		>
			<span class="flex items-center px-4 h-12 shrink-0 gap-2">
				<SearchOutline width="20" height="20" class="opacity-40" color="#2F5D50" aria-hidden="true" />

				<input
					type="search"
					bind:value={searchQuery}
					onfocus={() => isExpanded = true}
					placeholder="Keresés..."
					class="min-w-0 flex-1 text-base bg-transparent border-none outline-none text-[#2F5D50] py-2 font-bold placeholder:text-[#2F5D50]/40 [&::-webkit-search-cancel-button]:hidden"
				/>

				{#if searchQuery}
					<button
						type="button"
						onclick={() => {searchQuery = ""; searchResults = [];}}
						aria-label="Keresés törlése" class="text-[#2F5D50] opacity-50 hover:opacity-100 font-bold text-xl"
					>
					<CloseOutline class="w-5 h-5" /></button>
				{/if}
			</span>

			{#if isExpanded}
				<nav class="mx-3 flex shrink-0 gap-1.5 overflow-x-auto border-t border-[#2F5D50]/10 px-1 py-1.5 no-scrollbar">
					{#each ['adventure', 'user', 'list'] as type}
						<button
							type="button"
							onclick={() => { searchType = type; }}
							class="min-h-9 px-3 py-1.5 rounded-lg text-xs font-black uppercase tracking-wider transition-all
                {searchType === type ? 'bg-[#2F5D50] text-white' : 'bg-[#2F5D50]/10 text-[#2F5D50]'}"
						>
							{type === 'adventure' ? 'Kaland' : type === 'user' ? 'Játékos' : 'Lista'}
						</button>
					{/each}
				</nav>
				{#if searchError}
					<p role="alert" class="px-4 py-3 text-sm font-bold text-red-700">
						{searchError}
					</p>
				{/if}

				{#if searchResults.length > 0 || isSearching}
					<ul class="border-t-2 border-[#2F5D50]/10 overflow-y-auto no-scrollbar bg-white/30 flex-1">
						{#if isSearching}
							<li class="px-4 py-6 italic text-sm text-[#2F5D50]/60 text-center font-bold">
								Keresés...
							</li>
						{:else}
							{#each searchResults as res}
								<li>
									<button
										type="button"
										onclick={() => handleResultClick(res)}
										class="w-full min-h-12 text-left px-4 py-3 hover:bg-white/60 border-b border-[#2F5D50]/5 flex justify-between items-center group transition-colors"
									>
										<span class="block">
											<span class="block text-sm font-black text-[#2F5D50] group-hover:text-black">{res.title}</span>
											<span class="text-[11px] font-medium text-[#2F5D50]/60">
                    {res.description || (res.distanceInMeters ? `${res.distanceInMeters} m • ${res.averageTime} perc` : "")}
                  </span>
										</span>
										<span class="text-[#2F5D50] opacity-30 group-hover:opacity-100 font-black">❯</span>
									</button>
								</li>
							{/each}
						{/if}
					</ul>
				{/if}
				<a
					href={searchHref}
					class="flex min-h-11 shrink-0 items-center justify-between gap-3 border-t border-[#2F5D50]/10 px-4 text-sm font-bold text-[#2F5D50] hover:bg-white focus-visible:outline focus-visible:-outline-offset-2"
				>
					Bővebb nézet
					<ChevronRightOutline class="h-5 w-5" aria-hidden="true" />
				</a>
			{/if}
		</form>
	</section>

	<section bind:this={mapElement} class="flex-1 w-full z-0 saturate-[1.2] contrast-[1.05]"></section>

	{#if locationLoading || locationError}
		<div
			class="absolute inset-0 z-[1000] flex items-center justify-center bg-[#F5F2EA] px-6 pt-40 pb-24"
			role="status"
			aria-live="polite"
		>
			<div class="max-w-sm text-center text-[#2F5D50]">
				<p class="text-xl font-black">
					{locationError
						? 'A térkép most nem elérhető'
						: 'Helyzeted meghatározása…'}
				</p>

				{#if locationError}
					<p class="mt-3 text-sm leading-relaxed">
						{locationError}
					</p>
				{/if}

				{#if locationError}
					<button
						type="button"
						onclick={() => window.location.reload()}
						class="mt-6 rounded-2xl bg-[#2F5D50] px-6 py-3 font-bold text-white"
					>
						Oldal újratöltése
					</button>
				{/if}
			</div>
		</div>
	{/if}
</div>
<style>
    :global(.cityscape-popup .leaflet-popup-content-wrapper) {
        background: #F5F2EA !important;
        color: #2F5D50 !important;
        border-radius: 1.5rem !important;
        padding: 0 !important;
        overflow: hidden;
        box-shadow: 0 10px 25px rgba(0,0,0,0.2) !important;
    }

    :global(.cityscape-popup .leaflet-popup-tip) {
        background: #F5F2EA !important;
    }

    :global(.city-popup) {
        padding: 1.5rem;
        font-family: 'Josefin Sans', sans-serif;
        text-align: center;
    }

    :global(.city-popup h3) {
        margin: 0 0 10px 0;
        font-weight: 900;
        font-size: 1.1rem;
        color: #2F5D50;
    }

    :global(.city-popup .stats) {
        display: flex;
        justify-content: center;
        gap: 15px;
        font-size: 0.8rem;
        font-weight: 700;
        margin-bottom: 15px;
        opacity: 0.7;
    }

    :global(.city-popup a) {
        display: block;
        background: #2F5D50;
        color: white !important;
        padding: 0.6875rem 1.25rem;
        border-radius: 12px;
        text-decoration: none;
        font-weight: 900;
        text-transform: uppercase;
        font-size: 0.75rem;
        letter-spacing: 0.1em;
    }
</style>
