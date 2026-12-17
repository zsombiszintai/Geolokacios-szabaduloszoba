import { auth } from '$lib/auth.svelte';
import { onMount, onDestroy } from 'svelte';
import { page } from '$app/state';
import type { Map as LeafletMap, Marker } from 'leaflet';
import { beforeNavigate, goto, replaceState } from '$app/navigation';

type Coordinates = { lat: number; lon: number };
type TravelSample = Coordinates & { timestamp: number; accuracy: number };

const travelSampleIntervalMs = 10_000;

export function createGameplay() {
	const sessionId = $derived(Number(page.url.searchParams.get('sessionId')));
	const adventureId = $derived(page.url.searchParams.get('adventureId'));

	let adventureTitle = $state("Pozíció meghatározása...");
	let elapsedSec = $state(0);
	let clockOriginMs: number | undefined;
	let exiting = $state(false);
	let distanceToTarget = $state<number | null>(null);
	let distanceTravelled = 0;
	let travelAnchor: TravelSample | undefined;
	let latestFix: GeolocationPosition | undefined;
	let lastTravelSampleAt = 0;

	let accumulatedPoints = $state(0);

	let userPos = $state<Coordinates | null>(null);
	let allStations = $state<Station[]>([]);
	let lastStationId = $state<number | null>(null);

	let isRiddleOpen = $state(false);
	let isHintModalOpen = $state(false);
	let isExplanationOpen = $state(false);

	let activeHintsCount = $state(0);
	let currentHintViewIndex = $state(0);
	let compassUsedAtCurrentStation = $state(false);

	let targetBearing = $state<number | null>(null);
	let deviceHeading = $state<number | null>(null);
	let compassPermissionError = $state(false);
	const compassRotation = $derived(
		targetBearing === null || deviceHeading === null ? null : targetBearing - deviceHeading
	);

	let L: typeof import('leaflet');
	let map: LeafletMap | undefined;
	let playerMarker: Marker | undefined;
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

	type Station = {
		id: number; seqNumber: number; latitude: number; longitude: number;
		content: { riddle: string; hints: string[]; explanation: string } | null;
	};
	type Advance = { stationId: number; hintsUsed: number; compassUsed: boolean };
	type Checkpoint = {
		sessionId: number; adventureId: number; lastStationId: number; elapsedSec: number | null;
		distanceInMeters: number | null; points: number | null; completed: boolean;
		version: number; signature: string; lastRequestId: string | null; clockElapsedSec?: number;
	};
	type SaveRequest = {
		sessionId: number; version: number; signature: string; requestId: string;
		elapsedSec: number; distanceInMeters: number; advances: Advance[];
	};
	type LocalSave = {
		base: Checkpoint; elapsedSec: number; distanceInMeters: number; advances: Advance[];
		request?: SaveRequest; hints: number; compass: boolean; clockOriginMs?: number;
		travelAnchor?: TravelSample;
		adventure: { title: string; stations: Station[] };
	};

	const gameApi = 'https://api.zsomborszintai.com/api/game';
	let owner: string | undefined;
	let storageKey = '';
	let base: Checkpoint | undefined;
	let advances: Advance[] = [];
	let pendingRequest: SaveRequest | undefined;
	let pauseRequest: SaveRequest | undefined;
	let saving: Promise<boolean> | undefined;
	let saveConflict = $state(false);
	let saveError = $state('');

	function calculateDistance(p1: Coordinates, p2: Coordinates) {
		return L.latLng(p1.lat, p1.lon).distanceTo(L.latLng(p2.lat, p2.lon));
	}

	function validTravelSample(sample: TravelSample | undefined): sample is TravelSample {
		return !!sample && Number.isFinite(sample.lat) && Math.abs(sample.lat) <= 90 &&
			Number.isFinite(sample.lon) && Math.abs(sample.lon) <= 180 &&
			Number.isFinite(sample.accuracy) && sample.accuracy >= 0 && sample.accuracy <= 20 &&
			Number.isFinite(sample.timestamp) && sample.timestamp > 0;
	}

	function sampleTravel(force = false) {
		if (!latestFix || !base || gameLoading || gameError || locationError || finished) return;
		const { coords, timestamp } = latestFix;
		const sample = { lat: coords.latitude, lon: coords.longitude, accuracy: coords.accuracy, timestamp };
		if (!validTravelSample(sample)) return;
		if (!force && timestamp - lastTravelSampleAt < travelSampleIntervalMs) return;
		lastTravelSampleAt = timestamp;

		if (travelAnchor) {
			if (timestamp <= travelAnchor.timestamp) return;
			const segment = calculateDistance(travelAnchor, sample);
			// Small changes within the GPS uncertainty can come from a stationary player.
			const noiseThreshold = Math.max(5, (travelAnchor.accuracy + sample.accuracy) / 2);
			if (segment < noiseThreshold) return;
			distanceTravelled += segment;
		}

		travelAnchor = sample;
		persistProgress();
	}

	const stationIndex = $derived(allStations.findIndex(station => station.id === lastStationId));
	const currentTarget = $derived(stationIndex < 0 ? undefined : allStations[stationIndex + 1] ?? allStations[stationIndex]);
	const isFinalStation = $derived(currentTarget !== undefined && currentTarget.id === allStations.at(-1)?.id);
	const hasNextStation = $derived(stationIndex >= 0 && stationIndex + 1 < allStations.length);
	const clue = $derived(allStations[hasNextStation ? stationIndex : stationIndex - 1]?.content);

	const currentStationPoints = $derived.by(() => {
		if (compassUsedAtCurrentStation) return 0;
		return Math.max(1, 4 - activeHintsCount);
	});

	const totalHintTabs = $derived.by(() => {
		const hintsLength = clue?.hints?.length || 0;
		return compassUsedAtCurrentStation ? hintsLength + 1 : hintsLength;
	});

	function unlockNextHint() {
		const totalHints = clue?.hints?.length || 0;
		if (activeHintsCount < totalHints) {
			activeHintsCount++;
			currentHintViewIndex = activeHintsCount - 1;
			persistProgress();
		}
	}

	function useCompass() {
		compassUsedAtCurrentStation = true;
		currentHintViewIndex = (clue?.hints?.length || 0);
		persistProgress();
		void enableCompassSensor();
	}

	async function enableCompassSensor() {
		const orientation = window.DeviceOrientationEvent as (typeof DeviceOrientationEvent & {
			requestPermission?: () => Promise<string>;
		}) | undefined;
		try {
			compassPermissionError = !orientation ||
				(Boolean(orientation.requestPermission) && await orientation.requestPermission?.() !== 'granted');
		} catch {
			compassPermissionError = true;
		}
	}

	function updateHeading(event: DeviceOrientationEvent) {
		const compassHeading = (event as DeviceOrientationEvent & { webkitCompassHeading?: number }).webkitCompassHeading;
		const heading = compassHeading ?? (event.absolute && event.alpha !== null ? 360 - event.alpha : NaN);
		if (!Number.isFinite(heading) || heading < 0) return;
		const screenAngle = window.screen.orientation?.angle ?? window.orientation ?? 0;
		const nextHeading = heading + screenAngle;
		const previousHeading = deviceHeading ?? nextHeading;
		deviceHeading = previousHeading + ((((nextHeading - previousHeading) % 360) + 540) % 360 - 180);
	}

	function nextStation() {
		if (!isExplanationOpen || isFinalStation || lastStationId === null || exiting || pauseRequest) return;

		if (!currentTarget) return;

		advances.push({
			stationId: lastStationId,
			hintsUsed: activeHintsCount,
			compassUsed: compassUsedAtCurrentStation
		});
		accumulatedPoints += currentStationPoints;
		isExplanationOpen = false;
		lastStationId = currentTarget.id;
		activeHintsCount = 0;
		currentHintViewIndex = 0;
		compassUsedAtCurrentStation = false;
		isRiddleOpen = hasNextStation;
		if (userPos) updateLocation(userPos.lat, userPos.lon, false);
		persistProgress();
		void syncPendingProgress();
	}

	async function finishGame() {
		if (!isFinalStation || !isExplanationOpen || finishing || finished || exiting || pauseRequest) return;
		if (!auth.token) {
			finishError = 'A mentéshez bejelentkezés szükséges.';
			return;
		}

		sampleTravel(true);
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
			const request = createSaveRequest(base);
			if (hasNextStation && lastStationId !== null) {
				request.advances.push({
					stationId: lastStationId,
					hintsUsed: activeHintsCount,
					compassUsed: compassUsedAtCurrentStation
				});
			}
			const res = await sendProgress('finish', request);

			if (!res.ok) {
				throw new Error(`A befejezés mentése sikertelen (HTTP ${res.status}).`);
			}

			if (hasNextStation) accumulatedPoints += currentStationPoints;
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

	}

	function openReview() {
		if (!base) return;
		return goto('/completed-adventures?review=' + base.adventureId);
	}

	function updateLocation(newLat: number, newLon: number, checkArrival = true) {
		const isFirstFix = userPos === null;
		userPos = { lat: newLat, lon: newLon };

		if (isFirstFix) {
			initMap(newLat, newLon);
		}

		const target = currentTarget;
		if (target) {
			const dLon = (target.longitude - userPos.lon) * Math.PI / 180;
			const y = Math.sin(dLon) * Math.cos(target.latitude * Math.PI / 180);
			const x = Math.cos(userPos.lat * Math.PI / 180) * Math.sin(target.latitude * Math.PI / 180) -
				Math.sin(userPos.lat * Math.PI / 180) * Math.cos(target.latitude * Math.PI / 180) * Math.cos(dLon);
			targetBearing = (Math.atan2(y, x) * 180 / Math.PI + 360) % 360;

			distanceToTarget = calculateDistance(userPos, { lat: target.latitude, lon: target.longitude });


			if (
				checkArrival &&
				!gameLoading &&
				distanceToTarget < 15 &&
				locationAccuracy !== null &&
				locationAccuracy <= 20 &&
				!locationError &&
				!isExplanationOpen && !finished && !exiting && !pauseRequest
			) {
				isRiddleOpen = false;
				isHintModalOpen = false;
				isExplanationOpen = true;
				if (isFinalStation) void finishGame();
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

	function updateClock() {
		if (clockOriginMs !== undefined) {
			elapsedSec = Math.max(elapsedSec, Math.floor((Date.now() - clockOriginMs) / 1000));
		}
	}

	const elapsedLabel = $derived([
		Math.floor(elapsedSec / 3600),
		Math.floor(elapsedSec / 60) % 60,
		elapsedSec % 60
	].map(value => String(value).padStart(2, '0')).join(':'));

	function startTracking() {
		clearInterval(timerInterval);
		let nextSaveAt = elapsedSec + 60;
		timerInterval = setInterval(() => {
			updateClock();
			if (elapsedSec >= nextSaveAt) {
				nextSaveAt = elapsedSec + 60;
				void syncPendingProgress();
			}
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
				base, elapsedSec, distanceInMeters: distanceTravelled, advances, clockOriginMs, travelAnchor,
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
		updateClock();
		return {
			sessionId: saved.sessionId,
			version: saved.version,
			signature: saved.signature,
			requestId: crypto.randomUUID(),
			elapsedSec,
			distanceInMeters: Math.round(distanceTravelled),
			advances: advances.slice()
		};
	}

	function sendProgress(action: 'update' | 'finish' | 'pause', request: SaveRequest) {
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
			Math.round(distanceTravelled) === (base.distanceInMeters ?? 0)) return Promise.resolve(true);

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
		if (finishing || exiting || disposed || pauseRequest) return;
		const retrying = Boolean(pendingRequest);
		if (await syncGameProgress() && retrying && !finishing && !exiting && !disposed) {
			await syncGameProgress();
		}
	}

	function discardLocalSave() {
		clearLocalSave();
		window.location.reload();
	}

	function checkpointWhenHidden() {
		if (!finishing && !finished && !exiting) updateClock();
		if (document.visibilityState === 'hidden') {
			if (!finishing && !exiting && !pauseRequest) sampleTravel(true);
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
						latestFix = position;
						if (!finishing && !exiting && !pauseRequest) sampleTravel();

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
		window.addEventListener('deviceorientation', updateHeading);
		window.addEventListener('deviceorientationabsolute', updateHeading);
		window.addEventListener('online', syncPendingProgress);
		document.addEventListener('visibilitychange', checkpointWhenHidden);
		return () => {
			window.removeEventListener('deviceorientation', updateHeading);
			window.removeEventListener('deviceorientationabsolute', updateHeading);
			window.removeEventListener('online', syncPendingProgress);
			document.removeEventListener('visibilitychange', checkpointWhenHidden);
		};
	});

	$effect(() => {
		const token = auth.token;
		const activeSessionId = sessionId;
		const requestedAdventureId = adventureId;
		const fromSavedGame = page.url.searchParams.get('continue') === '1';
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
				const resumeUrl = `${gameApi}/session/${activeSessionId}/resume${fromSavedGame ? '?fromCheckpoint=true' : ''}`;
				const sessionResponse = await fetch(resumeUrl, { ...options, method: 'POST' })
					.catch(() => undefined);
				if (fromSavedGame && (!sessionResponse || sessionResponse.status >= 500)) {
					throw new Error('A mentett időponttól való folytatáshoz szerverkapcsolat szükséges.');
				}
				if (!sessionResponse?.ok && (!local || (sessionResponse && sessionResponse.status < 500))) {
					throw new Error('A mentés betöltése sikertelen.');
				}

				const saved: Checkpoint = sessionResponse?.ok ? await sessionResponse.json() : local!.base;
				if (disposed) return;

				if (saved.completed) {
					clearLocalSave();
					await goto('/completed-adventures?review=' + saved.adventureId, { replaceState: true });
					return;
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

				const stations = (data.stations as Station[])
					.filter((station) => station.seqNumber > 0)
					.sort((a, b) => a.seqNumber - b.seqNumber);

				base = saved;
				const acknowledged = local?.request && local.request.requestId === saved.lastRequestId;
				const draft = local && (local.base.version === saved.version || acknowledged) ? local : undefined;
				if (draft) {
					advances = acknowledged ? draft.advances.slice(draft.request!.advances.length) : draft.advances;
					if (!acknowledged && draft.request && draft.request.version === saved.version) {
						pendingRequest = { ...draft.request, signature: saved.signature };
					}
				} else if (local && (local.advances.length || local.request)) {
					saveConflict = true;
					throw new Error('A szerveren újabb mentés van. A függő helyi állás megmaradt ezen az eszközön.');
				}

				let stationIndex = stations.findIndex((station) => station.id === saved.lastStationId);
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

				const serverElapsed = saved.clockElapsedSec ?? saved.elapsedSec ?? 0;
				elapsedSec = fromSavedGame ? serverElapsed : Math.max(serverElapsed, draft?.elapsedSec ?? 0);
				clockOriginMs = !fromSavedGame && !sessionResponse?.ok && draft?.clockOriginMs !== undefined
					? draft.clockOriginMs : Date.now() - elapsedSec * 1000;
				updateClock();
				startTracking();
				if (fromSavedGame && sessionResponse?.ok) {
					const url = new URL(page.url);
					url.searchParams.delete('continue');
					replaceState(url, page.state);
				}
				distanceTravelled = Math.max(draft?.distanceInMeters ?? 0, saved.distanceInMeters ?? 0);
				travelAnchor = validTravelSample(draft?.travelAnchor) ? draft.travelAnchor : undefined;

				activeHintsCount = draft?.hints ?? 0;
				compassUsedAtCurrentStation = draft?.compass ?? false;
				currentHintViewIndex = compassUsedAtCurrentStation ? (clue?.hints?.length || 0) : 0;

				isExplanationOpen = false;
				isHintModalOpen = false;
				isRiddleOpen = Boolean(clue);

				gameError = '';
				gameLoading = false;
				sampleTravel();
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

	async function pauseForExit() {
		if (finishing || exiting) return false;
		if (base && !gameLoading && !gameError && !finished) {
			if (!pauseRequest) sampleTravel(true);
			exiting = true;
			try {
				await saving;
				if (pendingRequest && !(await syncGameProgress())) throw new Error();
				pauseRequest ??= createSaveRequest(base);
				const response = await sendProgress('pause', pauseRequest);
				if (!response.ok) {
					pauseRequest = undefined;
					throw new Error();
				}
				base = await response.json() as Checkpoint;
				advances = [];
				persistProgress();
				base = undefined;
				clearInterval(timerInterval);
			} catch {
				persistProgress();
				saveError = 'A kilépéshez és az időmérés szüneteltetéséhez szerverkapcsolat szükséges.';
				exiting = false;
				return false;
			}
		}
		return true;
	}

	beforeNavigate(({ cancel, to, willUnload }) => {
		if (willUnload || !to?.route.id || !base || finished || gameError) return;
		if (to.url.pathname === page.url.pathname && to.url.search === page.url.search) return;
		cancel();
		void pauseForExit().then(paused => {
			if (paused) return goto(to.url);
		});
	});

	async function exitGame() {
		if (!(await pauseForExit())) return;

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

	return {
		get saveError() { return saveError; },
		get saveConflict() { return saveConflict; },
		get gameError() { return gameError; },
		get elapsedLabel() { return elapsedLabel; },
		get adventureTitle() { return adventureTitle; },
		get userPos() { return userPos; },
		get distanceToTarget() { return distanceToTarget; },
		get gameLoading() { return gameLoading; },
		get locationError() { return locationError; },
		get hasNextStation() { return hasNextStation; },
		get isFinalStation() { return isFinalStation; },
		get isExplanationOpen() { return isExplanationOpen; },
		get finished() { return finished; },
		get isRiddleOpen() { return isRiddleOpen; },
		get currentTarget() { return currentTarget; },
		get clue() { return clue; },
		get isHintModalOpen() { return isHintModalOpen; },
		get currentHintViewIndex() { return currentHintViewIndex; },
		get activeHintsCount() { return activeHintsCount; },
		get compassRotation() { return compassRotation; },
		get compassPermissionError() { return compassPermissionError; },
		get totalHintTabs() { return totalHintTabs; },
		get compassUsedAtCurrentStation() { return compassUsedAtCurrentStation; },
		get accumulatedPoints() { return accumulatedPoints; },
		get currentStationPoints() { return currentStationPoints; },
		get finishError() { return finishError; },
		get finishing() { return finishing; },
		set isRiddleOpen(value: typeof isRiddleOpen) { isRiddleOpen = value; },
		set isHintModalOpen(value: typeof isHintModalOpen) { isHintModalOpen = value; },
		set currentHintViewIndex(value: typeof currentHintViewIndex) { currentHintViewIndex = value; },
		exitGame,
		discardLocalSave,
		nextStation,
		finishGame,
		openReview,
		unlockNextHint,
		useCompass,
		enableCompassSensor,
	};
}
