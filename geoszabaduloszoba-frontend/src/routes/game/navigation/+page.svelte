<script lang="ts">
	import { auth } from '$lib/auth.svelte';
	import 'leaflet/dist/leaflet.css';
	import { goto } from '$app/navigation';
	import 'leaflet-routing-machine/dist/leaflet-routing-machine.css';
	import { createNavigation } from './navigation.svelte';

	const navigation = createNavigation();
	const { adventureTitle, locationError, dataError, startError, userPos, firstStation, isStarting, checkArrival } = $derived(navigation);
</script>

<section class="isolate flex h-full min-h-0 flex-col bg-[#F5F2EA] font-josefin overflow-hidden relative">
	<header class="h-14 bg-[#775D4D] text-[#F5F2EA] flex items-center px-4 rounded-xl mx-2 shadow-lg z-10 shrink-0">
		<p class="flex-1 font-mono text-xs uppercase font-black text-yellow-400 animate-pulse">
			Navigáció...
		</p>
		<p class="flex-[2] text-center font-bold truncate px-2 text-sm italic">{adventureTitle}</p>
		<p class="flex-1 text-right text-xs">Menj a kiindulópontra!</p>
	</header>

	<section class="flex-1 min-h-0 m-2 rounded-3xl overflow-hidden shadow-2xl border-4 border-[#775D4D] relative bg-gray-200">
		<div id="map-container" class="w-full h-full z-0"></div>
		<button onclick={() => goto('/dashboard')} class="absolute top-4 left-4 z-[400] bg-[#775D4D] p-2 px-4 rounded-xl text-white text-[10px] font-black uppercase shadow-lg">
			Kilépés
		</button>
		{#if locationError || dataError || startError || !userPos || !firstStation || isStarting}
			<div
				class="absolute bottom-6 left-4 right-4 z-[450] rounded-2xl bg-[#F5F2EA]/95 p-4 text-center shadow-lg"
				role="status"
				aria-live="polite"
			>
				<p class="text-sm font-bold text-[#2F5D50]">
					{locationError || dataError || startError || (
						!userPos
							? 'Helyzeted meghatározása…'
							: !auth.token
								? 'Bejelentkezésre várunk…'
								: isStarting
									? 'Játék indítása…'
									: 'Első állomás betöltése…'
					)}
				</p>

				{#if startError && !locationError && !dataError}
					<button
						onclick={() => {
          navigation.startError = '';
          checkArrival();
        }}
						class="mt-3 rounded-xl bg-[#2F5D50] px-5 py-2 font-bold text-white"
					>
						Indítás újrapróbálása
					</button>
				{/if}

				{#if locationError || dataError}
					<button
						onclick={() => window.location.reload()}
						class="mt-3 rounded-xl bg-[#2F5D50] px-5 py-2 font-bold text-white"
					>
						Oldal újratöltése
					</button>
				{/if}
			</div>
		{/if}
	</section>
</section>

<style>
    #map-container { height: 100%; width: 100%; }

    #map-container :global(.leaflet-control-container) { display: none; }

    :global(.custom-user-marker) { filter: drop-shadow(0 4px 6px rgba(0,0,0,0.3)); }

    :global(.custom-station-marker) { filter: drop-shadow(0 0 8px rgba(34, 197, 94, 0.6)); }
</style>
