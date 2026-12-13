<script lang="ts">
	import { onMount } from 'svelte';
	import { page } from '$app/state';
	import { auth } from '$lib/auth.svelte';
	import { StarSolid, RefreshOutline, SearchOutline, CloseOutline } from 'flowbite-svelte-icons';

	interface CompletedAdventure {
		id: number;
		adventureId: number;
		adventureTitle: string;
		completedAt: string;
		distanceTravelled: number;
		durationSec: number;
		points: number | null;
		rating: number | null;
	}

	let adventures = $state<CompletedAdventure[]>([]);
	let selectedAdv = $state<CompletedAdventure | null>(null);
	let rating = $state(0);
	let reviewText = $state('');
	let searchTerm = $state('');
	let reviewTexts = $state<Record<number, string>>({});
	let savingReview = $state(false);
	let reviewError = $state('');

	let filteredAdventures = $derived(
		adventures.filter((a) => a.adventureTitle.toLowerCase().includes(searchTerm.toLowerCase()))
	);

	onMount(async () => {
		const res = await fetch('https://api.zsomborszintai.com/api/completed-adventures', {
			headers: { Authorization: `Bearer ${auth.token}` }
		});
		if (res.ok) adventures = await res.json();
		const reviews = await fetch('https://api.zsomborszintai.com/api/reviews/my', {
			headers: { Authorization: `Bearer ${auth.token}` }
		});
		if (reviews.ok) {
			for (const review of await reviews.json()) reviewTexts[review.adventureId] = review.reviewText || '';
		}
		const requestedReview = Number(page.url.searchParams.get('review'));
		const adventure = adventures.find(item => item.adventureId === requestedReview);
		if (adventure) openReview(adventure);
	});

	function openReview(adventure: CompletedAdventure) {
		selectedAdv = adventure;
		rating = adventure.rating ?? 0;
		reviewText = reviewTexts[adventure.adventureId] ?? '';
		reviewError = '';
	}

	function formatDuration(seconds: number) {
		const h = Math.floor(seconds / 3600);
		const m = Math.floor((seconds % 3600) / 60);
		const s = String(seconds % 60).padStart(2, '0');
		return h > 0 ? `${h}:${String(m).padStart(2, '0')}:${s}` : `${m}:${s}`;
	}

	async function postReview(e: SubmitEvent) {
		e.preventDefault();
		if (!selectedAdv || savingReview) return;
		if (rating < 1 || rating > 5) { reviewError = 'Válassz 1–5 csillagot.'; return; }
		const adventureId = selectedAdv.adventureId;
		savingReview = true;
		reviewError = '';
		try {
			const res = await fetch('https://api.zsomborszintai.com/api/reviews', {
				method: 'POST',
				headers: {
					'Content-Type': 'application/json',
					Authorization: `Bearer ${auth.token}`
				},
				body: JSON.stringify({ adventureId, rating, reviewText })
			});

			if (res.ok) {
				adventures = adventures.map((a) => (a.adventureId === adventureId ? { ...a, rating } : a));
				reviewTexts[adventureId] = reviewText;
				selectedAdv = null;
			} else {
				reviewError = 'Az értékelés mentése sikertelen. Próbáld újra.';
			}
		} catch {
			reviewError = 'Hálózati hiba történt. Próbáld újra.';
		} finally {
			savingReview = false;
		}
	}

	function formatDistance(meters: number) {
		return meters.toFixed(2);
	}

</script>

<section class="bg-[#F5F2EA] font-josefin px-4 pt-6 sm:px-6">

	<section class="relative mb-6 max-w-md mx-auto">
    <span class="absolute left-4 top-1/2 -translate-y-1/2 opacity-30">
      <SearchOutline width="18" height="18" class="" color="#2F5D50" aria-hidden="true" />
    </span>
		<input
			id="adventure-search"
			bind:value={searchTerm}
			type="search"
			placeholder="Keresés..."
			class="w-full h-11 pl-11 pr-4 text-sm bg-white/80 rounded-2xl border-b-4 border-[#2F5D50]/20 outline-none focus:border-[#2F5D50] transition-all text-[#2F5D50] font-bold shadow-sm"
		/>
	</section>

	<header class="mb-4">
		<h1 class="text-2xl font-black text-[#2F5D50] uppercase tracking-tight leading-none mb-2">
			Lejátszott<br/>Kalandok
		</h1>
		<span aria-hidden="true" class="block w-10 h-1 bg-[#8D7462] rounded-full"></span>
	</header>

	<header class="grid grid-cols-[minmax(0,1fr)_5rem_4rem] px-3 mb-2 text-[10px] font-black text-[#2F5D50] opacity-40 uppercase tracking-[0.2em]">
		<span>Kaland neve</span>
		<span class="text-center">Dátum</span>
		<span class="text-right">Értékelés</span>
	</header>

	<section class="space-y-2.5">
		{#each filteredAdventures as adv (adv.id)}
			<button
				onclick={() => openReview(adv)}
				class="grid grid-cols-[minmax(0,1fr)_5rem_4rem] w-full items-center bg-[#8D7462]/90 px-3 py-3 rounded-xl shadow-sm transition-all active:scale-[0.98] text-left border border-white/10"
			>
				<header class="overflow-hidden">
					<hgroup class="flex items-center gap-2">
						<h3 class="font-black text-white text-sm leading-tight truncate">{adv.adventureTitle}</h3>
					</hgroup>
				</header>

				<span class="block text-center">
					<time datetime={adv.completedAt} class="text-xs font-bold text-[#F5F2EA]/80">
						{new Date(adv.completedAt).toLocaleDateString('hu-HU')}
					</time>
				</span>

				<div class="flex justify-end items-center gap-1">
					{#if adv.rating}
						<RefreshOutline class="w-5 h-5 text-city-cream"/>
					{/if}
					<span class="bg-[#8D7462]/90 px-2 py-1 rounded-lg flex items-center gap-1 shadow-inner border border-white/10">
						<StarSolid class="w-5 h-5 text-yellow-400" />
					</span>
				</div>
			</button>
		{/each}
	</section>

	{#if selectedAdv}
		<dialog open class="fixed inset-0 z-[2000] flex h-full w-full items-center justify-center bg-black/60 p-4 backdrop-blur-sm border-none">
			<article class="w-full max-w-sm max-h-full overflow-y-auto rounded-3xl bg-[#F5F2EA] shadow-2xl border-2 border-[#8D7462]">

				<header class="p-4 pb-0 sm:px-6">
					<header class="flex items-start justify-between mb-3">
						<hgroup>
							<h3 class="text-xl font-black text-[#2F5D50] leading-tight">{selectedAdv.adventureTitle}</h3>
							{#if selectedAdv.rating}
								<span class="flex items-center gap-1 mt-1 text-[#8D7462]">
									<RefreshOutline class="w-4 h-4 text-city-brown"/>
									<span class="text-[10px] font-black uppercase tracking-widest">Értékeld újra</span>
								</span>
							{/if}
						</hgroup>
						<button disabled={savingReview} onclick={() => (selectedAdv = null)} class="flex size-11 shrink-0 items-center justify-center bg-white rounded-xl shadow-sm text-[#8D7462]" aria-label="Bezárás">
							<CloseOutline width="20" height="20" class="" aria-hidden="true" />
						</button>
					</header>

					<div class="grid grid-cols-2 sm:grid-cols-4 gap-2 py-2">
						<div class="bg-white/60 px-2 py-2 rounded-full border border-[#2F5D50]/10 flex flex-col items-center min-w-[80px]">
							<p class="text-[11px] font-bold text-city-brown">Pontszám</p>
							<p class="text-sm font-black text-[#2F5D50]">{selectedAdv.points ?? '–'}</p>
						</div>
							<div class="bg-white/60 px-2 py-2 rounded-full border border-[#2F5D50]/10 flex flex-col items-center min-w-[80px]">
								<p class="text-[11px] font-bold text-city-brown">Távolság</p>
								<p class="text-sm font-black text-[#2F5D50]">{formatDistance(selectedAdv.distanceTravelled)} m</p>
							</div>
						<div class="bg-white/60 px-2 py-2 rounded-full border border-[#2F5D50]/10 flex flex-col items-center min-w-[80px]">
							<p class="text-[11px] font-bold text-city-brown">Időtartam</p>
							<p class="text-sm font-black text-[#2F5D50]">{formatDuration(selectedAdv.durationSec)}</p>
						</div>
						<div class="bg-white/60 px-2 py-2 rounded-full border border-[#2F5D50]/10 flex flex-col items-center min-w-[80px]">
							<p class="text-[11px] font-bold text-city-brown">Dátum</p>
							<p class="text-[10px] font-black text-[#2F5D50]">{selectedAdv.completedAt}</p>
						</div>
					</div>
				</header>

				<form method="dialog" class="p-4 sm:px-6" onsubmit={postReview}>
					{#if reviewError}<p role="alert" class="mb-4 text-red-700">{reviewError}</p>{/if}
					<fieldset class="min-w-0 mb-4 text-center">
						<p class="mb-2 text-xs font-bold uppercase tracking-wide text-city-brown">Milyen volt a kaland?</p>
						<span class="flex justify-center gap-2">
							{#each [1, 2, 3, 4, 5] as star}
								<button
									type="button"
									disabled={savingReview}
									aria-label={`${star} csillag`} aria-pressed={rating === star} onclick={() => (rating = star)}
									class="flex size-10 items-center justify-center transition-all {star <= rating ? 'text-yellow-400 scale-110' : 'text-gray-300 opacity-40'}"
								>
									<StarSolid class="w-7 h-7" aria-hidden="true" />
								</button>
							{/each}
						</span>
					</fieldset>

					<fieldset class="min-w-0 space-y-2">
						<label for="review-text" class="ml-1 text-xs font-bold uppercase tracking-wide text-city-brown">Véleményed</label>
						<textarea
							id="review-text"
							maxlength="500"
							disabled={savingReview}
							bind:value={reviewText}
							placeholder="Meséld el a tapasztalataidat..."
							class="w-full h-24 rounded-xl bg-white p-3 text-[#2F5D50] font-medium placeholder-[#2F5D50]/30 outline-none border border-[#2F5D50]/5 focus:border-[#2F5D50] transition-all resize-none shadow-inner"
						></textarea>
					</fieldset>

					<button
						type="submit"
						disabled={savingReview || rating < 1}
						class="mt-4 min-h-11 w-full bg-[#2F5D50] text-white px-3 py-2 rounded-xl text-sm font-black uppercase tracking-wider shadow-sm active:scale-95 transition-all"
					>
						{selectedAdv.rating ? 'Értékelés frissítése' : 'Értékelés küldése'}
					</button>
				</form>
			</article>
		</dialog>
	{/if}
</section>
