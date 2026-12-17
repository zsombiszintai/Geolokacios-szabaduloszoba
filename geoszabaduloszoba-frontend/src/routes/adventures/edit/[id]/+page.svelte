<script lang="ts">
	import LoadingState from '$lib/components/LoadingState.svelte';
 import { ArrowLeftOutline, CloseOutline } from 'flowbite-svelte-icons';
	import { tick, untrack } from 'svelte';
	import { auth } from '$lib/auth.svelte.js';
	import { goto } from '$app/navigation';
	import { page } from '$app/state';

	const adventureId = $derived(page.params.id);
	const hasToken = $derived(Boolean(auth.token));

	let title = $state("");
	let description = $state("");
	let difficulty = $state(1);
	const difficultyLabels = ["Könnyű", "Közepes", "Nehéz"];

	let showMapModal = $state(false);
	let showLeaveModal = $state(false);
	let activeStationIndex = $state<number | null>(null);
	let errorMessage = $state("");
	let loading = $state(true);

	let L: any;
	let map: any;
	let tempMarker: any;

	interface StationContent {
		riddle: string;
		explanation: string;
		hints: string[];
	}

	interface Station {
		id: string;
		latitude: number | null;
		longitude: number | null;
		content: StationContent;
	}

	let stations = $state<Station[]>([]);

	$effect(() => {
		const id = adventureId;
		title = '';
		description = '';
		errorMessage = '';
		stations = [];
		difficulty = 1;
		showMapModal = false;
		showLeaveModal = false;
		activeStationIndex = null;
		loading = true;
		if (!id || !hasToken) return;

		const controller = new AbortController();
		// A token frissítése ne írja felül a szerkesztett adatokat.
		untrack(() => loadAdventure(id, controller.signal));
		return () => {
			controller.abort();
			map?.remove();
			map = null;
			tempMarker = null;
		};
	});

	async function loadAdventure(id: string, signal: AbortSignal) {
		try {
			const res = await fetch(`https://api.zsomborszintai.com/api/create-adventure/${id}`, {
				signal,
				headers: { 'Authorization': `Bearer ${auth.token}` }
			});
			if (signal.aborted) return;

			if (res.ok) {
				const data = await res.json();
				if (signal.aborted) return;
				title = data.title || "";
				description = data.description || "";

				const diffMap: Record<string, number> = { "EASY": 0, "MEDIUM": 1, "HARD": 2 };
				difficulty = diffMap[data.difficulty] ?? 1;

				if (data.stations && data.stations.length > 0) {
					stations = data.stations.map((s: any) => ({
						id: crypto.randomUUID(),
						latitude: s.latitude ?? null,
						longitude: s.longitude ?? null,
						content: {
							riddle: s.content?.riddle || "",
							explanation: s.content?.explanation || "",
							hints: s.content?.hints?.length === 3 ? s.content.hints : ["", "", ""]
						}
					}));
				} else {
					addStation();
				}
			} else if (res.status === 403) {
				goto('/adventures?error=unauthorized');
			} else {
				errorMessage = "Nem sikerült betölteni a kaland adatait.";
			}
		} catch (err) {
			if (signal.aborted) return;
			console.error(err);
			errorMessage = "Hálózati hiba a betöltéskor!";
		} finally {
			if (!signal.aborted) loading = false;
		}
	}

	function handleExit() {
		showLeaveModal = true;
	}

	async function saveDraft() {
		if (!auth.token) return;

		const difficultyEnum = ["EASY", "MEDIUM", "HARD"][difficulty];

		const adventureData = {
			title: title.trim() || "Cím nélküli piszkozat",
			description,
			difficulty: difficultyEnum,
			status: "DRAFT",
			stations: stations.map((s, index) => ({
				latitude: s.latitude,
				longitude: s.longitude,
				seqNumber: index + 1,
				content: index === stations.length - 1 ? null : s.content
			}))
		};

		try {
			const response = await fetch(`https://api.zsomborszintai.com/api/create-adventure/${adventureId}`, {
				method: 'PUT',
				headers: {
					'Content-Type': 'application/json',
					'Authorization': `Bearer ${auth.token}`
				},
				body: JSON.stringify(adventureData)
			});

			if (response.ok) {
				showLeaveModal = false;
				goto('/adventures');
			} else {
				alert("Nem sikerült frissíteni a piszkozatot.");
			}
		} catch (err) {
			console.error(err);
			alert("Hálózati hiba a mentéskor.");
		}
	}

	async function openMap(index: number) {
		activeStationIndex = index;
		showMapModal = true;
		await tick();
		initMap();
	}

	async function initMap() {
		if (!L) {
			L = await import('leaflet');
			import('leaflet/dist/leaflet.css');
		}

		if (!showMapModal || activeStationIndex === null) return;
		if (map) map.remove();

		const currentStation = stations[activeStationIndex!];
		const initialView: [number, number] = currentStation.latitude !== null && currentStation.longitude !== null
			? [currentStation.latitude, currentStation.longitude]
			: [46.076, 18.228];

		map = L.map('map-selector').setView(initialView, 14);
		L.tileLayer('https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png').addTo(map);

		if (currentStation.latitude !== null && currentStation.longitude !== null) {
			tempMarker = L.marker(initialView).addTo(map);
		}

		map.on('click', (e: any) => {
			const { lat, lng } = e.latlng;
			if (tempMarker) tempMarker.setLatLng(e.latlng);
			else tempMarker = L.marker(e.latlng).addTo(map);

			stations[activeStationIndex!].latitude = lat;
			stations[activeStationIndex!].longitude = lng;
		});

		setTimeout(() => map?.invalidateSize(), 100);
	}

	function saveAndClose() {
		if (activeStationIndex !== null && stations[activeStationIndex].latitude === null) {
			alert("Kérlek, bökj rá a helyszínre a térképen!");
			return;
		}
		showMapModal = false;
	}

	function addStation() {
		stations = [...stations, {
			id: crypto.randomUUID(),
			latitude: null,
			longitude: null,
			content: { riddle: "", explanation: "", hints: ["", "", ""] }
		}];
	}

	function removeStation(index: number) {
		stations = stations.filter((_, i) => i !== index);
	}

	// Publikálás (PUT status: PENDING)
	async function handleSubmit() {
		if (!auth.token) {
			errorMessage = "Nincs érvényes bejelentkezés!";
			return;
		}
		if (!title.trim() || !description.trim()) {
			errorMessage = "A kaland neve és leírása kötelező!";
			return;
		}

		if (stations.length < 2) {
			errorMessage = 'A kalandhoz kiindulópont és célállomás szükséges!';
			return;
		}

		for (let i = 0; i < stations.length; i++) {
			const s = stations[i];
			if (s.latitude === null || s.longitude === null) {
				errorMessage = `A(z) ${i + 1}. állomás helyszíne nincs kijelölve!`;
				return;
			}
			if (i === stations.length - 1) continue;

			if (!s.content.riddle.trim()) {
				errorMessage = `A(z) ${i + 2}. állomáshoz vezető rejtvény hiányzik!`;
				return;
			}
			if (!s.content.explanation.trim()) {
				errorMessage = `A(z) ${i + 2}. állomáshoz vezető rejtvény magyarázata (érdekesség) kötelező!`;
				return;
			}
			if (s.content.hints.some(h => !h.trim())) {
				errorMessage = `A(z) ${i + 2}. állomáshoz mind a 3 segítséget meg kell adnod!`;
				return;
			}
		}

		errorMessage = "";
		const difficultyEnum = ["EASY", "MEDIUM", "HARD"][difficulty];

		const adventureData = {
			title,
			description,
			status: "PENDING",
			difficulty: difficultyEnum,
			stations: stations.map((s, index) => ({
				latitude: s.latitude,
				longitude: s.longitude,
				seqNumber: index + 1,
				content: index === stations.length - 1 ? null : s.content
			}))
		};

		try {
			const response = await fetch(`https://api.zsomborszintai.com/api/create-adventure/${adventureId}`, {
				method: 'PUT',
				headers: {
					'Content-Type': 'application/json',
					'Authorization': `Bearer ${auth.token}`
				},
				body: JSON.stringify(adventureData)
			});

			if (response.ok) {
				goto('/adventures');
			} else if (response.status === 401) {
				errorMessage = "Lejárt a munkamenet! Kérlek, jelentkezz be újra.";
			} else {
				errorMessage = "Hiba történt a mentés során!";
			}
		} catch (err) {
			errorMessage = "Hálózati hiba történt!";
		}
	}

	function discardAndLeave() {
		showLeaveModal = false;
		goto('/adventures');
	}
</script>

<section class="min-h-screen bg-[#F5F2EA] px-6 pt-16 pb-32">
	{#if loading}
		<LoadingState message="Kaland betöltése..." class="min-h-[50vh]" visuallyHiddenMessage />
	{:else}
		<nav class="fixed top-16 left-0 w-full z-[100] p-4">
			<button
				onclick={handleExit}
				class="p-3 bg-white rounded-2xl shadow-sm text-[#8D7462] border-b-4 border-[#8D7462]/10 active:scale-95 transition-all"
			>
				<ArrowLeftOutline width="20" height="20" class="" aria-hidden="true" />
			</button>
		</nav>

		<header class="mb-10 mt-4">
			<h1 class="text-4xl font-black text-[#2F5D50] uppercase tracking-tight leading-none mb-2">
				Kaland<br/>Szerkesztése
			</h1>
			<span aria-hidden="true" class="block w-12 h-1.5 bg-[#8D7462] rounded-full"></span>
		</header>

		{#if errorMessage}
			<p role="alert" class="bg-red-100 border-l-4 border-red-500 text-red-700 p-4 rounded-xl mb-6 font-bold text-xs">
				{errorMessage}
			</p>
		{/if}

		<section class="space-y-4 mb-10">
			<span class="block relative">
				<input
					class="input-custom"
					placeholder="Kaland neve..."
					bind:value={title}
				/>
			</span>
			<textarea
				class="input-custom min-h-[120px] py-4"
				placeholder="Írj egy kedvcsináló leírást..."
				bind:value={description}
			></textarea>
		</section>

		<section class="mb-10 bg-white/50 p-6 rounded-[2rem] border-b-4 border-[#2F5D50]/10">
			<header class="flex justify-between items-center mb-4 px-2">
				<span class="label-city">Nehézségi szint</span>
				<span class="text-[#2F5D50] font-black uppercase text-xs">{difficultyLabels[difficulty]}</span>
			</header>
			<input type="range" min="0" max="2" bind:value={difficulty} class="slider-city w-full" />
		</section>

		<section class="space-y-6">
			<header class="flex justify-between items-center px-2">
				<h2 class="label-city">Állomások ({stations.length})</h2>
			</header>

			{#each stations as station, i (station.id)}
				<article class="bg-[#8D7462] p-6 rounded-[2.5rem] shadow-xl border border-white/10 relative overflow-hidden">
					<header class="flex justify-between items-start mb-6">
						<div class="flex items-center gap-3">
             <span class="w-10 h-10 rounded-2xl bg-white text-[#8D7462] flex items-center justify-center font-black text-lg shadow-md">
               {i + 1}
             </span>
							<hgroup>
								<p class="text-[10px] font-black text-white/50 uppercase tracking-widest leading-none">Állomás</p>
								<h3 class="text-white font-black text-xl tracking-tight">{i === stations.length - 1 ? 'Célállomás' : i === 0 ? 'Kiindulópont' : 'Helyszín'}</h3>
							</hgroup>
						</div>
						{#if stations.length > 2}
							<button onclick={() => removeStation(i)} class="p-2 bg-black/20 rounded-xl text-white/70 hover:text-white transition-colors">
								<CloseOutline width="18" height="18" class="" aria-hidden="true" />
							</button>
						{/if}
					</header>

					<fieldset class="min-w-0 space-y-5">
						{#if i === stations.length - 1}
							<p class="text-sm text-white">A kaland az ideérkezéssel ér véget.</p>
						{:else}
							<fieldset class="min-w-0 space-y-2">
								<legend class="text-[10px] font-black text-[#F5F2EA]/60 uppercase ml-2">Feladvány a(z) {i + 2}. állomáshoz</legend>
								<textarea
									aria-label="Feladvány" class="input-card-inner min-h-[80px]"
									placeholder="Add meg a rejtvényt..."
									bind:value={station.content.riddle}
								></textarea>
							</fieldset>

							<fieldset class="min-w-0 space-y-2">
								<legend class="text-[10px] font-black text-[#F5F2EA]/60 uppercase ml-2">Segítségek</legend>
								<span class="grid gap-2">
									<input class="input-card-inner text-sm" aria-label="1. Könnyű nyom" placeholder="1. Könnyű nyom" bind:value={station.content.hints[0]} />
									<input class="input-card-inner text-sm" aria-label="2. Konkrétabb segítség" placeholder="2. Konkrétabb segítség" bind:value={station.content.hints[1]} />
									<input class="input-card-inner text-sm" aria-label="3. Szinte a megoldás" placeholder="3. Szinte a megoldás" bind:value={station.content.hints[2]} />
								</span>
							</fieldset>

							<fieldset class="min-w-0 space-y-2">
								<legend class="text-[10px] font-black text-[#F5F2EA]/60 uppercase ml-2">Magyarázat</legend>
								<textarea
									aria-label="Magyarázat" class="input-card-inner min-h-[60px]"
									placeholder="Add meg a rejtvény magyarázatát..."
									bind:value={station.content.explanation}
								></textarea>
							</fieldset>
						{/if}

						<button
							type="button"
							onclick={() => openMap(i)}
							class="w-full py-4 rounded-2xl {station.latitude !== null ? 'bg-[#2F5D50]' : 'bg-white/10 border-2 border-dashed border-white/20'} text-white font-black text-[10px] uppercase tracking-[0.2em] transition-all active:scale-[0.98]"
						>
							{station.latitude !== null ? 'Helyszín rögzítve' : 'Jelöld ki a térképen'}
						</button>
					</fieldset>
				</article>
			{/each}

			<button
				class="w-full py-6 border-4 border-dashed border-[#8D7462]/20 rounded-[2.5rem] text-[#8D7462] font-black text-3xl hover:bg-[#8D7462]/5 transition-all"
				onclick={addStation}
			>
				+
			</button>
		</section>

		<footer class="fixed bottom-0 left-0 w-full p-6 bg-gradient-to-t from-[#F5F2EA] via-[#F5F2EA] to-transparent z-[100]">
			<button
				class="w-full bg-[#2F5D50] text-white py-5 rounded-[2rem] font-black uppercase tracking-[0.2em] shadow-2xl active:scale-95 transition-all disabled:opacity-30"
				onclick={handleSubmit}
				disabled={!title || stations.length < 2}
			>
				Módosítások Publikálása
			</button>
		</footer>
	{/if}
</section>

{#if showMapModal}
	<div class="fixed inset-0 z-[2000] bg-black/60 backdrop-blur-md p-4 flex items-center justify-center">
		<div class="bg-[#F5F2EA] w-full max-w-sm h-[80vh] rounded-[3rem] shadow-2xl flex flex-col overflow-hidden border-2 border-[#8D7462]">
			<div id="map-selector" class="flex-grow"></div>
			<footer class="p-6 bg-white">
				<button class="w-full bg-[#2F5D50] text-white py-4 rounded-2xl font-black uppercase tracking-widest" onclick={saveAndClose}>
					Mentés
				</button>
			</footer>
		</div>
	</div>
{/if}

{#if showLeaveModal}
	<div class="fixed inset-0 z-[3000] bg-black/60 backdrop-blur-md p-6 flex items-center justify-center">
		<section class="bg-[#F5F2EA] w-full max-w-sm rounded-[2.5rem] p-6 shadow-2xl border-2 border-[#8D7462] flex flex-col gap-4 text-center">
			<h3 class="text-xl font-black text-[#2F5D50] uppercase tracking-tight">Félkész kaland</h3>
			<p class="text-xs font-bold text-[#8D7462]">Szeretnéd elmenteni a módosításokat piszkozatként, mielőtt kilépsz?</p>

			<footer class="flex flex-col gap-2 mt-2">
				<button
					onclick={saveDraft}
					class="w-full bg-[#2F5D50] text-white py-3.5 rounded-2xl font-black uppercase text-xs tracking-wider shadow-md active:scale-95 transition-all"
				>
					Mentés piszkozatként
				</button>

				<button
					onclick={discardAndLeave}
					class="w-full bg-red-500/10 text-red-600 py-3.5 rounded-2xl font-black uppercase text-xs tracking-wider hover:bg-red-500/20 active:scale-95 transition-all"
				>
					Kilépés mentés nélkül
				</button>

				<button
					onclick={() => showLeaveModal = false}
					class="w-full py-2.5 font-bold text-xs text-gray-500 hover:text-gray-700"
				>
					Mégse
				</button>
			</footer>
		</section>
	</div>
{/if}

<style>
    @import url('https://fonts.googleapis.com/css2?family=Josefin+Sans:wght@400;600;700&display=swap');

    :global(body) {
        font-family: 'Josefin Sans', sans-serif;
    }

    .label-city {
        @apply text-[10px] font-black uppercase tracking-[0.2em] text-[#2F5D50] opacity-40;
    }

    .input-custom {
        @apply w-full h-14 px-6 bg-white rounded-2xl border-b-4 border-[#2F5D50]/10 outline-none focus:border-[#2F5D50] transition-all text-[#2F5D50] font-bold shadow-sm placeholder:text-[#2F5D50]/60 placeholder:font-normal;
    }

    .input-card-inner {
        @apply w-full bg-black/20 border border-white/10 rounded-2xl px-4 py-3 text-white font-bold outline-none focus:bg-black/30 transition-all placeholder:text-white/20 placeholder:font-normal;
    }

    .slider-city {
        @apply appearance-none h-2 bg-[#2F5D50]/10 rounded-full outline-none;
    }

    .slider-city::-webkit-slider-thumb {
        @apply appearance-none w-6 h-6 bg-[#2F5D50] rounded-full cursor-pointer shadow-lg border-4 border-white;
    }

    :global(.leaflet-container) {
        cursor: crosshair !important;
    }
</style>
