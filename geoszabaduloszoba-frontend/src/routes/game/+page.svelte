<script lang="ts">
	import { auth } from '$lib/auth.svelte';
	import { onMount, onDestroy } from 'svelte';
	import { page } from '$app/state';
	import type { Map as LeafletMap, Marker } from 'leaflet';
	import 'leaflet/dist/leaflet.css';
	import { goto } from '$app/navigation';
	import { QuestionCircleOutline, ArrowUpOutline, CheckCircleSolid, LightbulbOutline, ChevronLeftOutline, ChevronRightOutline} from 'flowbite-svelte-icons';

	const sessionId = $derived(Number(page.url.searchParams.get('sessionId')));
	const adventureId = $derived(page.url.searchParams.get('adventureId'));

	let adventureTitle = $state("Pozíció meghatározása...");
	let elapsedSec = $state(0);
	let distanceInMeters = $state(0);

	let accumulatedPoints = $state(0);

	let userPos = $state<{ lat: number; lon: number } | null>(null);
	let allStations = $state<any[]>([]);
	let lastStationId = $state<number | null>(null);

	let isRiddleOpen = $state(false);
	let isHintModalOpen = $state(false);
	let isExplanationOpen = $state(false);

	let activeHintsCount = $state(0);
	let currentHintViewIndex = $state(0);
	let compassUsedAtCurrentStation = $state(false);

	let compassRotation = $state(34);

	let L: typeof import('leaflet');
	let map: LeafletMap | undefined;
	let playerMarker: Marker | undefined;
	let destinationMarker: Marker | undefined;
	let watchId: number | undefined;
	let timerInterval: ReturnType<typeof setInterval> | undefined;

	let locationError = $state('');
	let gameError = $state('');
	let gameLoading = $state(true);
	let locationAccuracy = $state<number | null>(null);

	let finishing = $state(false);
	let finished = $state(false);
	let finishError = $state('');

	let disposed = false;
	let gameLoadStarted = false;
	const gameController = new AbortController();

	type Advance = { stationId: number; hintsUsed: number; compassUsed: boolean };
	type Checkpoint = {
		sessionId: number; adventureId: number; lastStationId: number; elapsedSec: number | null;
		distanceInMeters: number | null; points: number | null; completed: boolean;
		version: number; signature: string; lastRequestId: string | null;
	};
	type SaveRequest = {
		sessionId: number; version: number; signature: string; requestId: string;
		elapsedSec: number; distanceInMeters: number; advances: Advance[];
	};
	type LocalSave = {
		base: Checkpoint; elapsedSec: number; distanceInMeters: number; advances: Advance[];
		request?: SaveRequest; hints: number; compass: boolean;
		adventure: { title: string; stations: any[] };
	};

	const gameApi = 'https://api.zsomborszintai.com/api/game';
	let owner: string | undefined;
	let storageKey = '';
	let base: Checkpoint | undefined;
	let advances: Advance[] = [];
	let pendingRequest: SaveRequest | undefined;
	let saving: Promise<boolean> | undefined;
	let saveConflict = $state(false);
	let saveError = $state('');

	function calculateDistance(p1: {lat: number, lon: number}, p2: {lat: number, lon: number}) {
		return L.latLng(p1.lat, p1.lon).distanceTo(L.latLng(p2.lat, p2.lon));
	}

	const currentTarget = $derived(() => {
		if (allStations.length === 0 || lastStationId === null) return null;
		return allStations.find(s => s.id === lastStationId);
	});
	const isFinalStation = $derived(
		lastStationId !== null && lastStationId === allStations.at(-1)?.id
	);

	const currentStationPoints = $derived(() => {
		if (compassUsedAtCurrentStation) return 0;
		return Math.max(1, 4 - activeHintsCount);
	});

	const totalHintTabs = $derived(() => {
		const hintsLength = currentTarget()?.content?.hints?.length || 0;
		return compassUsedAtCurrentStation ? hintsLength + 1 : hintsLength;
	});

	function unlockNextHint() {
		const totalHints = currentTarget()?.content?.hints?.length || 0;
		if (activeHintsCount < totalHints) {
			activeHintsCount++;
			currentHintViewIndex = activeHintsCount - 1;
			persistProgress();
		}
	}

	function useCompass() {
		compassUsedAtCurrentStation = true;
		currentHintViewIndex = (currentTarget()?.content?.hints?.length || 0);
		persistProgress();
	}

	function nextStation() {
		if (!isExplanationOpen || isFinalStation || lastStationId === null) return;

		const currentIndex = allStations.findIndex(
			station => station.id === lastStationId
		);

		if (currentIndex < 0) return;

		advances.push({
			stationId: lastStationId,
			hintsUsed: activeHintsCount,
			compassUsed: compassUsedAtCurrentStation
		});
		accumulatedPoints += currentStationPoints();
		isExplanationOpen = false;
		lastStationId = allStations[currentIndex + 1].id;
		activeHintsCount = 0;
		currentHintViewIndex = 0;
		compassUsedAtCurrentStation = false;
		isRiddleOpen = !isFinalStation;
		if (userPos) updateLocation(userPos.lat, userPos.lon, false);
		persistProgress();
		void syncPendingProgress();
		if (userPos && isFinalStation) updateLocation(userPos.lat, userPos.lon);
	}

	async function finishGame() {
		if (!isFinalStation || finishing || finished) return;
		if (!auth.token) {
			finishError = 'A mentéshez bejelentkezés szükséges.';
			return;
		}

		finishing = true;
		finishError = '';
		clearInterval(timerInterval);

		persistProgress();
		try {
			await saving;
			if (pendingRequest && !(await syncGameProgress())) {
				throw new Error('Az állás szinkronizálása függőben van. Próbáld újra, ha van kapcsolat.');
			}
			if (!base || saveConflict || auth.subject !== owner) {
				throw new Error('A befejezéshez előbb töltsd be újra a mentést.');
			}
			const res = await sendProgress('finish', createSaveRequest(base));

			if (!res.ok) {
				throw new Error(`A befejezés mentése sikertelen (HTTP ${res.status}).`);
			}

			finished = true;
			clearLocalSave();
		} catch (error) {
			finishError = error instanceof Error
				? error.message
				: 'A mentés sikertelen. Próbáld újra.';

			return;
		} finally {
			finishing = false;
			if (!finished) startTracking();
		}

		await goto('/dashboard');
	}

	function updateLocation(newLat: number, newLon: number, checkArrival = true) {
		const isFirstFix = userPos === null;
		userPos = { lat: newLat, lon: newLon };

		if (isFirstFix) {
			initMap(newLat, newLon);
		}

		const target = currentTarget();
		if (target) {
			const dLon = (target.longitude - userPos.lon) * Math.PI / 180;
			const y = Math.sin(dLon) * Math.cos(target.latitude * Math.PI / 180);
			const x = Math.cos(userPos.lat * Math.PI / 180) * Math.sin(target.latitude * Math.PI / 180) -
				Math.sin(userPos.lat * Math.PI / 180) * Math.cos(target.latitude * Math.PI / 180) * Math.cos(dLon);
			compassRotation = (Math.atan2(y, x) * 180 / Math.PI + 360) % 360;

			distanceInMeters = calculateDistance(userPos, { lat: target.latitude, lon: target.longitude });

			if (isFinalStation && map && !destinationMarker) {
				destinationMarker = L.marker([target.latitude, target.longitude], {
					title: 'Célállomás',
					alt: 'Célállomás'
				}).addTo(map).bindTooltip('Célállomás');
				map.fitBounds([[newLat, newLon], [target.latitude, target.longitude]], {
					padding: [36, 36],
					maxZoom: 17
				});
			}

			if (
				checkArrival &&
				!gameLoading &&
				distanceInMeters < 15 &&
				locationAccuracy !== null &&
				locationAccuracy <= 20 &&
				!locationError &&
				!isExplanationOpen
			) {
				isRiddleOpen = false;
				isHintModalOpen = false;
				if (isFinalStation) {
					if (!finishError) void finishGame();
				} else {
					isExplanationOpen = true;
				}
			}
		}

		if (playerMarker) playerMarker.setLatLng([newLat, newLon]);
	}

	function initMap(lat: number, lon: number) {
		map = L.map('map-container', { zoomControl: false }).setView([lat, lon], 16);
		L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png').addTo(map);

		const userIcon = L.divIcon({
			className: 'custom-user-marker',
			html: `<div class="relative flex items-center justify-center">
                <div class="absolute w-8 h-8 bg-blue-500 rounded-full opacity-30 animate-ping"></div>
                <div class="relative w-5 h-5 bg-blue-600 rounded-full border-2 border-white shadow-lg"></div>
             </div>`,
			iconSize: [32, 32], iconAnchor: [16, 16]
		});

		playerMarker = L.marker([lat, lon], { icon: userIcon }).addTo(map);
	}

	function startTracking() {
		clearInterval(timerInterval);

		timerInterval = setInterval(() => {
			if (
				gameLoading ||
				gameError ||
				locationError ||
				!userPos ||
				finishing ||
				finished
			) return;

			elapsedSec++;

			if (elapsedSec % 10 === 0) persistProgress();
			if (elapsedSec % 60 === 0) void syncGameProgress();
		}, 1000);
	}

	function readLocalSave(): LocalSave | undefined {
		try {
			const json = localStorage.getItem(storageKey);
			if (!json) return;
			const local: LocalSave = JSON.parse(json);
			if (local.base?.sessionId === sessionId && Number.isSafeInteger(local.base.version) &&
				typeof local.base.signature === 'string' && Array.isArray(local.advances) &&
				Array.isArray(local.adventure?.stations) && Number.isSafeInteger(local.elapsedSec) &&
				Number.isFinite(local.distanceInMeters)) return local;
		} catch {
			// Storage may be unavailable or contain an unreadable draft.
		}
	}

	function clearLocalSave() {
		try {
			localStorage.removeItem(storageKey);
		} catch {
			// The server has already confirmed completion.
		}
	}

	function persistProgress(): boolean {
		if (!base || gameLoading || gameError || finished || owner !== auth.subject ||
			base.sessionId !== sessionId) return false;
		try {
			const local: LocalSave = {
				base, elapsedSec, distanceInMeters, advances,
				request: pendingRequest, hints: activeHintsCount, compass: compassUsedAtCurrentStation,
				adventure: { title: adventureTitle, stations: allStations }
			};
			localStorage.setItem(storageKey, JSON.stringify(local));
			return true;
		} catch {
			saveError = 'A böngésző nem tudta helyben menteni az állást.';
			return false;
		}
	}

	function createSaveRequest(saved: Checkpoint): SaveRequest {
		return {
			sessionId: saved.sessionId,
			version: saved.version,
			signature: saved.signature,
			requestId: crypto.randomUUID(),
			elapsedSec,
			distanceInMeters: Math.round(distanceInMeters),
			advances: advances.slice()
		};
	}

	function sendProgress(action: 'update' | 'finish', request: SaveRequest) {
		return fetch(`${gameApi}/${action}`, {
			method: 'POST',
			headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${auth.token}` },
			body: JSON.stringify(request),
			signal: AbortSignal.timeout(10000)
		});
	}

	function syncGameProgress(): Promise<boolean> {
		if (saving) return saving;
		if (!base || gameLoading || gameError || finished || saveConflict || !auth.token ||
			owner !== auth.subject || base.sessionId !== sessionId) return Promise.resolve(false);
		if (!pendingRequest && advances.length === 0 && elapsedSec === (base.elapsedSec ?? 0) &&
			Math.round(distanceInMeters) === (base.distanceInMeters ?? 0)) return Promise.resolve(true);

		if (!navigator.onLine) {
			saveError = persistProgress()
				? 'Az állás ezen az eszközön mentve van. A szerveres mentés függőben van.'
				: 'Az állás mentése sikertelen. Ellenőrizd a kapcsolatot!';
			return Promise.resolve(false);
		}

		const request = pendingRequest ?? createSaveRequest(base);
		pendingRequest = request;
		persistProgress();
		saving = (async () => {
			try {
				const response = await sendProgress('update', request);
				if (response.status === 409) {
					saveConflict = true;
					saveError = 'A szerveres mentés verziója megváltozott. A szinkronhoz nyisd meg újra a játékot.';
					return false;
				}
				if (!response.ok) throw new Error(`HTTP ${response.status}`);

				base = await response.json() as Checkpoint;
				advances.splice(0, request.advances.length);
				pendingRequest = undefined;
				saveError = '';
				if (!disposed) persistProgress();
				return true;
			} catch {
				saveError = !disposed && persistProgress()
					? 'Az állás ezen az eszközön mentve van. A szerveres mentés függőben van.'
					: 'Az állás mentése sikertelen. Ellenőrizd a kapcsolatot!';
				return false;
			}
		})().finally(() => { saving = undefined; });
		return saving;
	}

	async function syncPendingProgress() {
		if (finishing || disposed) return;
		const retrying = Boolean(pendingRequest);
		if (await syncGameProgress() && retrying && !finishing && !disposed) {
			await syncGameProgress();
		}
	}

	function discardLocalSave() {
		clearLocalSave();
		window.location.reload();
	}

	function checkpointWhenHidden() {
		if (document.visibilityState === 'hidden') {
			persistProgress();
			syncPendingProgress();
		}
	}

	onMount(() => {
		async function initializeLocation() {
			if (!navigator.geolocation) {
				locationError = 'Ez a böngésző nem támogatja a helymeghatározást.';
				return;
			}

			try {
				L = await import('leaflet');
				if (disposed) return;

				watchId = navigator.geolocation.watchPosition(
					(position) => {
						if (disposed) return;

						locationError = '';
						locationAccuracy = position.coords.accuracy;

						updateLocation(
							position.coords.latitude,
							position.coords.longitude
						);
					},
					(error) => {
						if (disposed) return;

						locationError =
							error.code === 1
								? 'A játékhoz helyhozzáférés szükséges. Engedélyezd a webhelybeállításokban, majd próbáld újra.'
								: error.code === 2
									? 'A helyzeted jelenleg nem állapítható meg. Ellenőrizd a telefon helymeghatározását.'
									: 'A helymeghatározás túllépte az időkorlátot. Új helyzetre várunk…';
					},
					{
						enableHighAccuracy: true,
						timeout: 20000,
						maximumAge: 0
					}
				);
			} catch (error) {
				if (disposed) return;

				console.error('Térkép inicializálási hiba:', error);
				gameError = 'Nem sikerült betölteni a térképet.';
			}
		}

		void initializeLocation();
		startTracking();
		window.addEventListener('online', syncPendingProgress);
		document.addEventListener('visibilitychange', checkpointWhenHidden);
		return () => {
			window.removeEventListener('online', syncPendingProgress);
			document.removeEventListener('visibilitychange', checkpointWhenHidden);
		};
	});

	$effect(() => {
		const token = auth.token;
		const activeSessionId = sessionId;
		const requestedAdventureId = adventureId;
		const subject = auth.subject;

		if (!token || !subject || gameLoadStarted) return;

		if (!Number.isSafeInteger(activeSessionId) || activeSessionId <= 0) {
			gameError = 'Hiányzó vagy hibás mentésazonosító.';
			gameLoading = false;
			return;
		}

		gameLoadStarted = true;
		owner = subject;
		storageKey = `game-save:${subject}:${activeSessionId}`;

		async function loadGame() {
			try {
				const options = {
					headers: { Authorization: `Bearer ${token}` },
					signal: AbortSignal.any([gameController.signal, AbortSignal.timeout(10000)])
				};

				const local = readLocalSave();
				const sessionResponse = await fetch(`${gameApi}/session/${activeSessionId}`, options)
					.catch(() => undefined);
				if (!sessionResponse?.ok && (!local || (sessionResponse && sessionResponse.status < 500))) {
					throw new Error('A mentés betöltése sikertelen.');
				}

				const saved: Checkpoint = sessionResponse?.ok ? await sessionResponse.json() : local!.base;
				if (disposed) return;

				if (saved.completed) {
					clearLocalSave();
					throw new Error('Ezt a játékmenetet már befejezted.');
				}

				if (
					requestedAdventureId &&
					String(saved.adventureId) !== requestedAdventureId
				) {
					throw new Error('A mentés nem ehhez a kalandhoz tartozik.');
				}

				const response = sessionResponse?.ok ? await fetch(
					`https://api.zsomborszintai.com/api/adventures/${saved.adventureId}`, options
				).catch(() => undefined) : undefined;
				const cachedAdventure = local?.base.adventureId === saved.adventureId ? local.adventure : undefined;
				if (!response?.ok && (!cachedAdventure || (response && response.status < 500))) {
					throw new Error('A kaland betöltése sikertelen.');
				}
				const data = response?.ok ? await response.json() : cachedAdventure;
				if (disposed) return;

				if (!Array.isArray(data.stations)) {
					throw new Error('A kaland állomásai nem tölthetők be.');
				}

				const stations = data.stations
					.filter((station: any) => station.seqNumber > 0)
					.sort((a: any, b: any) => a.seqNumber - b.seqNumber);

				base = saved;
				const acknowledged = local?.request && local.request.requestId === saved.lastRequestId;
				const draft = local && (local.base.version === saved.version || acknowledged) ? local : undefined;
				if (draft) {
					advances = acknowledged ? draft.advances.slice(draft.request!.advances.length) : draft.advances;
					if (!acknowledged && draft.request && draft.request.version === saved.version) {
						pendingRequest = { ...draft.request, signature: saved.signature };
					}
				} else if (local && (local.advances.length || local.request ||
					local.elapsedSec > (local.base.elapsedSec ?? 0))) {
					saveConflict = true;
					throw new Error('A szerveren újabb mentés van. A függő helyi állás megmaradt ezen az eszközön.');
				}

				let stationIndex = stations.findIndex((station: any) => station.id === saved.lastStationId);
				accumulatedPoints = saved.points ?? 0;
				for (const advance of advances) {
					if (stations[stationIndex]?.id !== advance.stationId || !stations[stationIndex + 1]) {
						throw new Error('A helyi mentés állomássorrendje érvénytelen.');
					}
					accumulatedPoints += advance.compassUsed ? 0 : Math.max(1, 4 - advance.hintsUsed);
					stationIndex++;
				}

				const savedStation = stations[stationIndex];

				if (!savedStation) {
					throw new Error(
						'A mentett állomás már nem található ebben a kalandban.'
					);
				}

				adventureTitle = data.title;
				allStations = stations;
				lastStationId = savedStation.id;

				elapsedSec = Math.max(saved.elapsedSec ?? 0, draft?.elapsedSec ?? 0);
				distanceInMeters = draft?.distanceInMeters ?? saved.distanceInMeters ?? 0;

				activeHintsCount = draft?.hints ?? 0;
				currentHintViewIndex = 0;
				compassUsedAtCurrentStation = draft?.compass ?? false;

				isExplanationOpen = false;
				isHintModalOpen = false;
				isRiddleOpen = !isFinalStation;

				gameError = '';
				gameLoading = false;
				persistProgress();
				if (draft) syncPendingProgress();
				if (userPos) updateLocation(userPos.lat, userPos.lon);
			} catch (error) {
				if (disposed) return;

				gameError = error instanceof Error
					? error.message
					: 'A mentés betöltése sikertelen.';

				gameLoading = false;
			}
		}

		void loadGame();
	});

	async function exitGame() {
		if (finishing) return;

		if (!gameLoading && !gameError && !finished) {
			const savedLocally = persistProgress();
			const sync = syncGameProgress();
			if (!savedLocally && !(await sync)) return;
		}

		if (!adventureId) {
			await goto('/dashboard');
			return;
		}

		const coordinates = userPos
			? `?lat=${userPos.lat}&lon=${userPos.lon}`
			: '';

		await goto(
			`/adventures/${encodeURIComponent(adventureId)}${coordinates}`
		);
	}

	onDestroy(() => {
		persistProgress();
		disposed = true;
		gameController.abort();

		clearInterval(timerInterval);

		if (
			typeof navigator !== 'undefined' &&
			navigator.geolocation &&
			watchId !== undefined
		) {
			navigator.geolocation.clearWatch(watchId);
		}

		map?.remove();
		map = undefined;
		playerMarker = undefined;
	});
</script>

<section class="game-page isolate flex min-h-0 flex-col bg-[#F5F2EA] font-josefin overflow-hidden relative">
	{#if saveError}
		<p
			role="alert"
			class="relative z-[900] bg-red-50 px-4 py-2 text-sm font-bold text-red-700"
		>
			{saveError}
			{#if saveConflict && !gameError}
				<button class="underline" onclick={() => window.location.reload()}>Újrabetöltés</button>
			{/if}
		</p>
	{/if}

	<header class="h-14 bg-[#775D4D] text-[#F5F2EA] flex items-center px-4 rounded-xl mx-2 shadow-lg z-10 shrink-0">
		<p class="flex-1 font-mono text-sm tracking-tighter">
			{new Date(elapsedSec * 1000).toISOString().substr(11, 8)}
		</p>
		<p class="flex-[2] text-center font-bold truncate px-2 text-sm italic">{adventureTitle}</p>
		<span class="flex-1 text-right text-sm font-bold">
			{#if userPos !== null}{Math.round(distanceInMeters)} m{:else}... m{/if}
		</span>
	</header>

	<section class="flex-1 min-h-0 m-2 rounded-3xl overflow-hidden shadow-2xl border-4 border-[#775D4D] relative bg-gray-200">

		<button
			onclick={exitGame}
			class="absolute top-4 left-4 z-[450] bg-[#775D4D] p-2 px-4 rounded-xl text-white text-[10px] font-black uppercase shadow-lg active:scale-95 transition-transform"
		>
			Kilépés
		</button>

		<div id="map-container" class="w-full h-full z-0"></div>

		{#if !userPos || gameLoading || locationError || gameError}
			<div
				class="absolute inset-0 flex flex-col items-center justify-center bg-[#F5F2EA] z-[800] gap-4 p-6 text-center"
				role="status"
				aria-live="polite"
			>
				<p class="text-sm font-bold text-[#775D4D]">
					{locationError || gameError || (
						!userPos
							? 'Helyzeted meghatározása…'
							: !auth.token
								? 'Bejelentkezésre várunk…'
								: 'Kaland betöltése…'
					)}
				</p>

				{#if saveConflict && gameError}
					<button
						onclick={discardLocalSave}
						class="bg-[#775D4D] text-white px-6 py-3 rounded-xl font-bold"
					>
						Helyi állás elvetése és szerveres mentés betöltése
					</button>
				{:else if locationError || gameError}
					<button
						onclick={() => window.location.reload()}
						class="bg-[#775D4D] text-white px-6 py-3 rounded-xl font-bold"
					>
						Újrapróbálás
					</button>
				{/if}

				<button
					onclick={exitGame}
					class="text-[#775D4D] underline font-bold"
				>
					Kilépés
				</button>
			</div>
		{/if}

		{#if isFinalStation}
			<div class="absolute inset-x-4 bottom-6 z-[450] rounded-xl bg-[#F5F2EA] p-4 text-center font-bold text-[#2F5D50] shadow">
				{#if finishError}
					<p role="alert" class="text-red-700">{finishError}</p>
					<button onclick={finishGame} class="mt-2 underline">Befejezés újrapróbálása</button>
				{:else}
					<p role="status">{finishing ? 'A teljesítés mentése…' : 'Menj a térképen jelölt célállomáshoz!'}</p>
				{/if}
			</div>
		{:else}
		<nav class="absolute bottom-6 left-0 right-0 px-6 flex justify-between items-center z-[450]">
			<button onclick={() => isRiddleOpen = true} class="bg-city-brown w-14 h-14 rounded-full shadow-xl flex items-center justify-center border-2 border-city-cream">
				<QuestionCircleOutline class="w-8 h-8 text-white" />
			</button>

			<button onclick={() => isHintModalOpen = true} class="bg-city-brown w-14 h-14 rounded-full shadow-xl flex items-center justify-center border-2 border-city-cream active:scale-95 transition-transform">
				<LightbulbOutline class="w-8 h-8 text-white" />
			</button>
		</nav>
		{/if}

		{#if isRiddleOpen}
			<div class="absolute inset-0 z-[500] bg-[#775D4D]/90 backdrop-blur-sm flex items-center justify-center p-6 text-center">
				<section class="bg-[#F5F2EA] p-8 rounded-3xl shadow-2xl border-t-8 border-[#775D4D] max-w-xs">
					<h3 class="text-[#775D4D] font-black uppercase tracking-widest mb-4 text-xs">{currentTarget()?.seqNumber}. állomás – Rejtvény</h3>
					<p class="text-gray-800 italic font-medium">{currentTarget()?.content?.riddle || "Keresd az állomást!"}</p>
					<button onclick={() => isRiddleOpen = false} class="mt-6 bg-[#775D4D] text-white px-6 py-2 rounded-full font-bold text-xs uppercase">Bezárás</button>
				</section>
			</div>
		{/if}

		{#if isHintModalOpen}
			<div class="absolute inset-0 z-[600] bg-black/60 backdrop-blur-md flex items-center justify-center p-4">
				<section class="bg-[#F5F2EA] w-full max-w-xs rounded-3xl p-6 shadow-2xl border-t-8 border-[#775D4D]">
					<h3 class="text-city-brown font-black uppercase text-[10px] tracking-widest mb-2 text-center">
						{currentHintViewIndex === (currentTarget()?.content?.hints?.length || 0) ? 'Iránytű' : 'Segítség'}
					</h3>

					<div class="min-h-[120px] flex flex-col items-center justify-center text-center py-4">
						{#if activeHintsCount === 0}
							<p class="text-gray-600">Biztosan segítséget kérsz?</p>
							<p class="text-red-500 text-xs font-bold mt-1">(-1 pont)</p>
						{:else if currentHintViewIndex === (currentTarget()?.content?.hints?.length || 0)}
							<div class="flex flex-col items-center gap-2 animate-fade-in">
								<p class="text-xs text-gray-500 mb-1">Kövesd a nyilat a cél felé!</p>
								<span style="transform: rotate({compassRotation}deg)" class="transition-transform duration-300 w-16 h-16 rounded-full bg-red-600 flex items-center justify-center shadow-lg">
									<ArrowUpOutline class="w-10 h-10 text-white" />
								</span>
							</div>
						{:else}
							<p class="italic text-gray-800">
								{currentTarget()?.content?.hints?.[currentHintViewIndex] || "Nincs elérhető hint."}
							</p>
						{/if}
					</div>

					<footer class="flex flex-col gap-2 mt-4">
						{#if activeHintsCount === 0}
							<button onclick={unlockNextHint} class="bg-[#775D4D] text-white py-3 rounded-xl font-bold uppercase text-xs">Igen, kérem</button>
						{:else}
							<nav class="flex justify-between items-center bg-gray-100 rounded-xl p-2 mb-2">
								<button disabled={currentHintViewIndex === 0} onclick={() => currentHintViewIndex--} class="p-1 disabled:opacity-20">
									<ChevronLeftOutline/>
								</button>

								<span class="text-xs font-bold">{currentHintViewIndex + 1} / {totalHintTabs()}</span>

								<button
									disabled={currentHintViewIndex === totalHintTabs() - 1 || currentHintViewIndex === activeHintsCount - 1}
									onclick={() => currentHintViewIndex++}
									class="p-1 disabled:opacity-20"
								>
									<ChevronRightOutline/>
								</button>
							</nav>

							{#if activeHintsCount < (currentTarget()?.content?.hints?.length || 0)}
								<button onclick={unlockNextHint} class="bg-city-brown text-city-cream py-3 rounded-xl text-[10px] font-bold uppercase">Újabb hint (-1 pont)</button>
							{:else}
								{#if activeHintsCount === (currentTarget()?.content?.hints?.length || 0) && !compassUsedAtCurrentStation}
									<button onclick={useCompass} class="bg-red-500 text-white py-3 rounded-xl text-[10px] font-bold uppercase">Iránytű aktiválása (0 pont)</button>
								{/if}
							{/if}
						{/if}
						<button onclick={() => isHintModalOpen = false} class="text-gray-400 text-[10px] font-bold uppercase mt-2">Bezárás</button>
					</footer>
				</section>
			</div>
		{/if}

		{#if isExplanationOpen}
			<div class="absolute inset-0 z-[700] bg-[#2F5D50]/90 backdrop-blur-xl flex items-center justify-center p-4">
				<section class="bg-white w-full max-w-sm rounded-[40px] p-8 text-center shadow-2xl">
					<CheckCircleSolid class="w-16 h-16 text-green-500 mx-auto mb-4" />
					<h2 class="text-2xl font-black text-[#2F5D50]">Sikerült!</h2>
					<p class="bg-green-100 text-green-700 py-1 px-3 rounded-full text-xs font-bold inline-block my-2">+{currentStationPoints()} PONT</p>

					<p class="text-left bg-gray-50 p-4 rounded-2xl my-4 text-sm italic text-gray-600 border-l-4 border-[#2F5D50]">
						{currentTarget()?.content?.explanation}
					</p>

					<button
						onclick={nextStation}
						disabled={finishing}
						class="w-full bg-[#2F5D50] text-white py-4 rounded-2xl font-black uppercase disabled:opacity-50"
					>
						Következő állomás
					</button>
				</section>
			</div>
		{/if}
	</section>
</section>

<style>
    .game-page { height: calc(100vh - 10rem); height: calc(100dvh - 10rem); }
    #map-container { height: 100%; width: 100%; }
    :global(.leaflet-control-container) { display: none !important; }
</style>
