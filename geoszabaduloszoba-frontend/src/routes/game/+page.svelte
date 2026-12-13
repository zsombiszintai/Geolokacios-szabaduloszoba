<script lang="ts">
	import { auth } from '$lib/auth.svelte';
	import 'leaflet/dist/leaflet.css';
	import { goto } from '$app/navigation';
	import { QuestionCircleOutline, ArrowUpOutline, CheckCircleSolid, LightbulbOutline, ChevronLeftOutline, ChevronRightOutline} from 'flowbite-svelte-icons';
	import { createGameplay } from './gameplay.svelte';

	const game = createGameplay();
	const {
		saveError, saveConflict, gameError, elapsedLabel, adventureTitle, userPos, distanceToTarget,
		gameLoading, locationError, hasNextStation, isFinalStation, isExplanationOpen, finished,
		isRiddleOpen, currentTarget, clue, isHintModalOpen, currentHintViewIndex, activeHintsCount,
		compassRotation, totalHintTabs, compassUsedAtCurrentStation, accumulatedPoints,
		currentStationPoints, finishError, finishing, exitGame, discardLocalSave, nextStation,
		finishGame, openReview, unlockNextHint, useCompass
	} = $derived(game);
</script>

<section class="game-page isolate flex min-h-0 flex-col bg-[#F5F2EA] font-josefin overflow-hidden relative">
	{#if saveError}
		<p
			role="alert"
			class="absolute top-28 inset-x-2 z-[900] rounded-xl bg-red-50 px-4 py-2 text-sm font-bold text-red-700"
		>
			{saveError}
			{#if saveConflict && !gameError}
				<button class="underline" onclick={() => window.location.reload()}>Újrabetöltés</button>
			{/if}
		</p>
	{/if}

	<header class="h-11 bg-[#775D4D] text-[#F5F2EA] flex items-center px-4 rounded-xl mx-2 mt-2 shadow-lg z-10 shrink-0">
		<p class="flex-1 font-mono text-sm tracking-tighter">
			{elapsedLabel}
		</p>
		<p class="flex-[2] text-center font-bold truncate px-2 text-sm italic">{adventureTitle}</p>
		<span class="flex-1 text-right text-sm font-bold">
			{#if distanceToTarget !== null}{Math.round(distanceToTarget)} m{:else}... m{/if}
		</span>
	</header>

	<section class="absolute inset-0 overflow-hidden bg-gray-200">

		<button
			onclick={exitGame}
			class="absolute top-16 left-4 z-[450] bg-[#775D4D] p-2 px-4 rounded-xl text-white text-[10px] font-black uppercase shadow-lg active:scale-95 transition-transform"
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

		{#if clue && !isExplanationOpen}
		<nav class="absolute bottom-4 left-0 right-0 px-4 flex justify-between items-center z-[450]">
			<button onclick={() => game.isRiddleOpen = true} class="bg-city-brown w-12 h-12 rounded-full shadow-xl flex items-center justify-center border-2 border-city-cream">
				<QuestionCircleOutline class="w-6 h-6 text-white" />
			</button>

			<button onclick={() => game.isHintModalOpen = true} class="bg-city-brown w-12 h-12 rounded-full shadow-xl flex items-center justify-center border-2 border-city-cream active:scale-95 transition-transform">
				<LightbulbOutline class="w-6 h-6 text-white" />
			</button>
		</nav>
		{/if}

		{#if isRiddleOpen}
			<div class="absolute inset-0 z-[500] bg-[#775D4D]/90 backdrop-blur-sm flex items-center justify-center p-6 text-center">
				<section class="bg-[#F5F2EA] p-8 rounded-3xl shadow-2xl border-t-8 border-[#775D4D] max-w-xs">
					<h3 class="text-[#775D4D] font-black uppercase tracking-widest mb-4 text-xs">Rejtvény a(z) {currentTarget?.seqNumber}. állomáshoz</h3>
					<p class="text-gray-800 italic font-medium">{clue?.riddle || "Keresd az állomást!"}</p>
					<button onclick={() => game.isRiddleOpen = false} class="mt-6 bg-[#775D4D] text-white px-6 py-2 rounded-full font-bold text-xs uppercase">Bezárás</button>
				</section>
			</div>
		{/if}

		{#if isHintModalOpen}
			<div class="absolute inset-0 z-[600] bg-black/60 backdrop-blur-md flex items-center justify-center p-4">
				<section class="bg-[#F5F2EA] w-full max-w-xs rounded-3xl p-6 shadow-2xl border-t-8 border-[#775D4D]">
					<h3 class="text-city-brown font-black uppercase text-[10px] tracking-widest mb-2 text-center">
						{compassUsedAtCurrentStation && currentHintViewIndex === (clue?.hints?.length || 0) ? 'Iránytű' : 'Segítség'}
					</h3>

					<div class="min-h-[120px] flex flex-col items-center justify-center text-center py-4">
						{#if compassUsedAtCurrentStation && currentHintViewIndex === (clue?.hints?.length || 0)}
							{#if compassRotation === null}
								<p class="text-sm text-gray-600">
									{game.compassPermissionError ? 'Az irányérzékelő nem érhető el. Ellenőrizd a böngésző engedélyeit.' : 'Várakozás a telefon irányára és a helyzetedre. Tartsd a telefont vízszintesen.'}
								</p>
								<button onclick={game.enableCompassSensor} class="mt-2 text-sm font-bold text-city-brown">Irányérzékelő engedélyezése</button>
							{:else}
								<div class="flex flex-col items-center gap-2 animate-fade-in">
									<p class="text-xs text-gray-500 mb-1">Kövesd a nyilat a cél felé!</p>
									<span style="transform: rotate({compassRotation}deg)" class="transition-transform duration-300 w-16 h-16 rounded-full bg-red-600 flex items-center justify-center shadow-lg">
										<ArrowUpOutline class="w-10 h-10 text-white" />
									</span>
								</div>
							{/if}
						{:else if activeHintsCount === 0 && (clue?.hints?.length || 0) > 0}
							<p class="text-gray-600">Biztosan segítséget kérsz?</p>
							<p class="text-red-500 text-xs font-bold mt-1">(-1 pont)</p>
						{:else if activeHintsCount > 0}
							<p class="italic text-gray-800">
								{clue?.hints?.[currentHintViewIndex] || "Nincs elérhető hint."}
							</p>
						{/if}
					</div>

					<footer class="flex flex-col gap-2 mt-4">
						{#if activeHintsCount === 0 && (clue?.hints?.length || 0) > 0}
							<button onclick={unlockNextHint} class="bg-[#775D4D] text-white py-3 rounded-xl font-bold uppercase text-xs">Igen, kérem</button>
						{:else}
							{#if activeHintsCount > 0}
							<nav class="flex justify-between items-center bg-gray-100 rounded-xl p-2 mb-2">
								<button disabled={currentHintViewIndex === 0} onclick={() => game.currentHintViewIndex--} class="p-1 disabled:opacity-20">
									<ChevronLeftOutline/>
								</button>

								<span class="text-xs font-bold">{currentHintViewIndex + 1} / {totalHintTabs()}</span>

								<button
									disabled={currentHintViewIndex >= activeHintsCount - 1 + Number(compassUsedAtCurrentStation)}
									onclick={() => game.currentHintViewIndex++}
									class="p-1 disabled:opacity-20"
								>
									<ChevronRightOutline/>
								</button>
							</nav>
							{/if}

							{#if activeHintsCount < (clue?.hints?.length || 0)}
								<button onclick={unlockNextHint} class="bg-city-brown text-city-cream py-3 rounded-xl text-[10px] font-bold uppercase">Újabb hint (-1 pont)</button>
							{:else}
								{#if activeHintsCount === (clue?.hints?.length || 0) && !compassUsedAtCurrentStation}
									<button onclick={useCompass} class="bg-red-500 text-white py-3 rounded-xl text-[10px] font-bold uppercase">Iránytű aktiválása (0 pont)</button>
								{/if}
							{/if}
						{/if}
						<button onclick={() => game.isHintModalOpen = false} class="text-gray-400 text-[10px] font-bold uppercase mt-2">Bezárás</button>
					</footer>
				</section>
			</div>
		{/if}

		{#if currentTarget && (isExplanationOpen || finished)}
			<div class="absolute inset-0 z-[700] bg-[#2F5D50]/90 backdrop-blur-xl flex items-center justify-center p-4">
				<section class="bg-white w-full max-w-sm rounded-[40px] p-8 text-center shadow-2xl">
					<CheckCircleSolid class="w-16 h-16 text-green-500 mx-auto mb-4" />
					<h2 class="text-2xl font-black text-[#2F5D50]">
						Megérkeztél a(z) {currentTarget.seqNumber}. állomáshoz.
					</h2>
					{#if finished}
						<p class="mt-2 font-bold text-[#2F5D50]">Sikeresen teljesítetted a kalandot!</p>
					{/if}
					{#if finished || hasNextStation}
					<p class="bg-green-100 text-green-700 py-1 px-3 rounded-full text-xs font-bold inline-block my-2">{finished ? accumulatedPoints : '+' + currentStationPoints()} PONT</p>
					{/if}
					{#if clue?.explanation}

					<p class="text-left bg-gray-50 p-4 rounded-2xl my-4 text-sm italic text-gray-600 border-l-4 border-[#2F5D50]">
						{clue?.explanation}
					</p>
					{/if}
					{#if finishError}<p role="alert" class="mb-3 text-red-700">{finishError}</p>{/if}

					<button
						onclick={finished ? openReview : isFinalStation ? finishGame : nextStation}
						disabled={finishing}
						class="w-full bg-[#2F5D50] text-white py-4 rounded-2xl font-black uppercase disabled:opacity-50"
					>
						{finished ? 'Kaland értékelése' : finishing ? 'Teljesítés mentése…' : isFinalStation ? 'Mentés újrapróbálása' : 'Következő feladvány'}
					</button>
					{#if finished}<button class="mt-3 underline" onclick={() => goto('/dashboard')}>Vissza a kezdőlapra</button>{/if}
				</section>
			</div>
		{/if}
	</section>
</section>

<style>
    .game-page { height: 100%; }
    #map-container { height: 100%; width: 100%; }
    #map-container :global(.leaflet-control-container) { display: none; }
</style>
