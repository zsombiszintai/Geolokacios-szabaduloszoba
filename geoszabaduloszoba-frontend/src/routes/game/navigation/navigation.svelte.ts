import { auth } from '$lib/auth.svelte';
import { onMount, onDestroy } from 'svelte';
import { page } from '$app/state';
import type { Map as LeafletMap, Marker } from 'leaflet';
import type { RoutingControl, RoutingMachine } from 'leaflet-routing-machine';
import { goto } from '$app/navigation';

export function createNavigation() {
	const adventureId = $derived(page.url.searchParams.get('id'));

	let adventureTitle = $state("Pozíció meghatározása...");
	let userPos = $state<{ lat: number; lon: number } | null>(null);
	let firstStation = $state<{ latitude: number; longitude: number } | null>(null);

	let L: typeof import('leaflet');
	let map: LeafletMap | undefined;
	let playerMarker: Marker | undefined;
	let targetMarker: Marker | null = null;
	let routingControl: RoutingControl | null = null;
	let watchId: number | undefined;

	let locationError = $state('');
	let dataError = $state('');
	let startError = $state('');
	let isStarting = $state(false);

	let accuracy = Infinity;
	let lastFixAt = 0;
	let disposed = false;
	let detailsRequested = false;
	let startRequested = false;
	let lastRouteUpdate = 0;

	const controller = new AbortController();

	function calculateDistance(p1: {lat: number, lon: number}, p2: {lat: number, lon: number}) {
		return L.latLng(p1.lat, p1.lon).distanceTo(L.latLng(p2.lat, p2.lon));
	}

	async function setupPathfinder(start: {lat: number, lon: number}, end: {lat: number, lon: number}) {
		if (!map) return;
		if (routingControl) map.removeControl(routingControl);
		if (targetMarker) map.removeLayer(targetMarker);

		const stationIcon = L.divIcon({
			className: 'custom-station-marker',
			html: `<div class="w-6 h-6 bg-green-500 rounded-full border-4 border-white shadow-lg animate-pulse"></div>`,
			iconSize: [24, 24], iconAnchor: [12, 12]
		});

		targetMarker = L.marker([end.lat, end.lon], { icon: stationIcon }).addTo(map);

		const { Routing } = L as typeof L & RoutingMachine;
		routingControl = Routing.control({
			waypoints: [L.latLng(start.lat, start.lon), L.latLng(end.lat, end.lon)],
			lineOptions: { styles: [{ color: '#2F5D50', weight: 6, opacity: 0.8 }] },
			addWaypoints: false,
			draggableWaypoints: false,
			show: false,
			createMarker: () => null
		}).addTo(map);
	}

	function updateLocation(newLat: number, newLon: number) {
		if (disposed) return;

		userPos = { lat: newLat, lon: newLon };

		if (!map) {
			initMap(newLat, newLon);
		} else {
			playerMarker?.setLatLng([newLat, newLon]);
			map.panTo([newLat, newLon]);
		}

		if (
			firstStation &&
			routingControl &&
			Date.now() - lastRouteUpdate >= 10000
		) {
			lastRouteUpdate = Date.now();

			routingControl.setWaypoints([
				L.latLng(newLat, newLon),
				L.latLng(firstStation.latitude, firstStation.longitude)
			]);
		}

		checkArrival();
	}

	function checkArrival() {
		if (
			!userPos ||
			!firstStation ||
			!auth.token ||
			locationError ||
			accuracy > 20 ||
			Date.now() - lastFixAt > 15000 ||
			startRequested ||
			startError
		) return;

		const distance = calculateDistance(userPos, {
			lat: firstStation.latitude,
			lon: firstStation.longitude
		});

		if (distance < 15) {
			void triggerGameStart();
		}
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

	async function fetchAdventureDetails(lat: number, lon: number) {
		try {
			const response = await fetch(
				`https://api.zsomborszintai.com/api/adventures/${encodeURIComponent(adventureId!)}?lat=${lat}&lon=${lon}`,
				{
					headers: { Authorization: `Bearer ${auth.token}` },
					signal: controller.signal
				}
			);

			if (!response.ok) {
				throw new Error(`HTTP ${response.status}`);
			}

			const data = await response.json();
			if (disposed) return;

			if (!Array.isArray(data.stations) || data.stations.length === 0) {
				throw new Error('Nincs elérhető állomás.');
			}

			const station = data.stations.find((item: { seqNumber: number }) => item.seqNumber === 1);

			if (
				!station ||
				!Number.isFinite(station.latitude) ||
				!Number.isFinite(station.longitude)
			) {
				throw new Error('Az első állomás koordinátái hibásak.');
			}

			adventureTitle = data.title;
			firstStation = station;

			await setupPathfinder(
				userPos ?? { lat, lon },
				{ lat: station.latitude, lon: station.longitude }
			);

			lastRouteUpdate = Date.now();

			checkArrival();
		} catch (error) {
			if (disposed) return;

			console.error('Adatbetöltési hiba:', error);
			dataError = 'A kaland betöltése sikertelen. Töltsd újra az oldalt.';
		}
	}

	$effect(() => {
		const position = userPos;
		const token = auth.token;
		const id = adventureId;

		if (!position || !token || detailsRequested) return;

		if (!id) {
			dataError = 'Hiányzik a kaland azonosítója.';
			return;
		}

		detailsRequested = true;
		void fetchAdventureDetails(position.lat, position.lon);
	});

	async function triggerGameStart() {
		if (
			disposed ||
			startRequested ||
			!auth.token ||
			!adventureId ||
			!userPos ||
			!firstStation ||
			locationError ||
			accuracy > 20 ||
			Date.now() - lastFixAt > 15000
		) return;

		const distance = calculateDistance(userPos, {
			lat: firstStation.latitude,
			lon: firstStation.longitude
		});

		if (distance >= 15) return;

		startRequested = true;
		isStarting = true;
		startError = '';

		try {
			const response = await fetch(
				`https://api.zsomborszintai.com/api/game/start/${encodeURIComponent(adventureId)}`,
				{
					method: 'POST',
					headers: { Authorization: `Bearer ${auth.token}` },
					signal: controller.signal
				}
			);

			if (!response.ok) {
				throw new Error(`HTTP ${response.status}`);
			}

			const sessionId = await response.json();
			if (disposed) return;

			await goto(
				`/game?sessionId=${encodeURIComponent(String(sessionId))}&adventureId=${encodeURIComponent(adventureId)}`
			);
		} catch (error) {
			if (disposed) return;

			console.error('Játékindítási hiba:', error);
			startRequested = false;
			startError = 'A játék indítása sikertelen. Próbáld újra.';
		} finally {
			if (!disposed) isStarting = false;
		}
	}

	onMount(() => {
		async function initialize() {
			if (!navigator.geolocation) {
				locationError = 'A böngésző nem támogatja a helymeghatározást.';
				return;
			}

			try {
				const leaflet = await import('leaflet');
				L = leaflet.default ?? leaflet;

				await import('leaflet-routing-machine');
				if (disposed) return;

				watchId = navigator.geolocation.watchPosition(
					(position) => {
						if (disposed) return;

						locationError = '';
						accuracy = position.coords.accuracy;
						lastFixAt = position.timestamp;

						updateLocation(
							position.coords.latitude,
							position.coords.longitude
						);
					},
					(error) => {
						if (disposed) return;

						locationError =
							error.code === 1
								? 'Engedélyezd a helyhozzáférést a webhelybeállításokban, majd töltsd újra az oldalt.'
								: error.code === 2
									? 'Nem sikerült meghatározni a helyzeted. Ellenőrizd a telefon helymeghatározását.'
									: 'A helymeghatározás túl sokáig tartott. Új helyzetre várunk…';
					},
					{
						enableHighAccuracy: true,
						timeout: 20000,
						maximumAge: 0
					}
				);
			} catch (error) {
				if (disposed) return;

				console.error('Térképbetöltési hiba:', error);
				dataError = 'A térkép betöltése sikertelen.';
			}
		}

		void initialize();
	});

	onDestroy(() => {
		disposed = true;
		controller.abort();

		if (
			typeof navigator !== 'undefined' &&
			navigator.geolocation &&
			watchId !== undefined
		) {
			navigator.geolocation.clearWatch(watchId);
		}

		map?.remove();
	});

	return {
		get adventureTitle() { return adventureTitle; },
		get locationError() { return locationError; },
		get dataError() { return dataError; },
		get startError() { return startError; },
		get userPos() { return userPos; },
		get firstStation() { return firstStation; },
		get isStarting() { return isStarting; },
		set startError(value: typeof startError) { startError = value; },
		checkArrival,
	};
}
