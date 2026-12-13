<script lang="ts">
	import { SearchOutline, TrashBinOutline } from 'flowbite-svelte-icons';
	import ConfirmDialog from '$lib/components/ConfirmDialog.svelte';
	import { auth } from '$lib/auth.svelte.js';
	import { onMount } from 'svelte';
	import { goto } from '$app/navigation';

	type AbandonedSave = {
		sessionId: number;
		adventureId: number;
		title: string;
		lastStationSeq: number | null;
		lastSavedAt?: string | null;
	};

	const saveDateFormat = new Intl.DateTimeFormat('hu-HU', {
		dateStyle: 'medium',
		timeStyle: 'short'
	});

	let abandonedAdventures = $state<AbandonedSave[]>([]);
	let loading = $state(true);
	let deletingSessionId = $state<number | null>(null);
	let saveToDelete = $state<AbandonedSave | null>(null);
	let deleteError = $state('');

	let searchTerm = $state("");

	let filteredAdventures = $derived(
		abandonedAdventures.filter(a =>
			(a.title || "").toLowerCase().includes(searchTerm.toLowerCase())
		)
	);

	async function fetchAbandonedAdventures() {
		if (!auth.token) return;

		try {
			const res = await fetch('https://api.zsomborszintai.com/api/adventures/abandoned-all', {
				headers: { 'Authorization': `Bearer ${auth.token}` }
			});

			if (res.ok) {
				abandonedAdventures = await res.json();
			}
		} catch (err) {
			console.error("Hiba a listázáskor:", err);
		} finally {
			loading = false;
		}
	}

	async function deleteSave() {
		const save = saveToDelete;
		if (!save || deletingSessionId !== null) return;

		deletingSessionId = save.sessionId;
		deleteError = '';
		const subject = auth.subject;
		try {
			const response = await fetch(`https://api.zsomborszintai.com/api/game/session/${save.sessionId}`, {
				method: 'DELETE',
				headers: { Authorization: `Bearer ${auth.token}` }
			});
			if (response.status !== 204) {
				deleteError = response.status === 409
					? 'Ez a játékmenet már befejeződött.'
					: 'A mentett állás törlése sikertelen.';
				return;
			}
			abandonedAdventures = abandonedAdventures.filter(item => item.sessionId !== save.sessionId);
			try {
				if (subject) localStorage.removeItem(`game-save:${subject}:${save.sessionId}`);
			} catch (error) {
				console.warn('A helyi játékmentés nem törölhető:', error);
			}
		} catch {
			deleteError = 'A mentett állás törlése sikertelen.';
		} finally {
			deletingSessionId = null;
			saveToDelete = null;
		}
	}

	onMount(fetchAbandonedAdventures);
</script>

<section class="flex flex-col px-4 sm:px-6 pt-6 pb-20 min-h-screen bg-[#F5F2EA]">

	<section class="relative mb-6 w-full max-w-md mx-auto">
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
			Félbehagyott<br/>Kalandok
		</h1>
		<span aria-hidden="true" class="block w-10 h-1 bg-[#8D7462] rounded-full"></span>
	</header>
	
	<section class="max-w-md">
		<h2 class="label-city mb-6">Mentett állások</h2>
		{#if deleteError}
			<p role="alert" class="mb-4 text-sm font-semibold text-red-700">{deleteError}</p>
		{/if}

		<div class="space-y-8">
			{#if loading}
				<p class="text-left py-4 italic opacity-50 text-[#2F5D50]">Adatok lehívása...</p>
			{:else if filteredAdventures.length === 0}
				<div class="bg-white/30 p-6 rounded-xl border-2 border-dashed border-[#2F5D50]/10">
					<p class="text-[#2F5D50] opacity-50 italic">Nincs ilyen mentésed.</p>
				</div>
			{:else}
				{#each filteredAdventures as item (item.sessionId)}
					<article class="bg-city-brown/90 p-6 rounded-xl border-2 border-[#F5F2EA] shadow-[8px_8px_0px_0px_rgba(47,93,80,0.1)] flex flex-col items-start transition-transform active:scale-[0.98]">

        <span class="text-[10px] font-black bg-[#8D7462] text-[#F5F2EA] px-2 py-1 rounded mb-4 uppercase tracking-wider border border-[#F5F2EA]/20">
          Mentett állás
        </span>

						<h3 class="text-2xl font-bold text-[#F5F2EA] leading-tight mb-1 text-left">
							{item.title || 'Ismeretlen kaland'}
						</h3>

						<p class="text-sm text-[#F5F2EA] opacity-80 mb-6 font-medium text-left">
							{#if item.lastStationSeq}
								Utolsó mentett állomás: {item.lastStationSeq}.
							{:else}
								Mentett kaland
							{/if}
							<span class="mt-1 block">
								Utolsó mentés:
								{#if item.lastSavedAt}
									<time datetime={item.lastSavedAt}>{saveDateFormat.format(new Date(item.lastSavedAt))}</time>
								{:else}
									ismeretlen
								{/if}
							</span>
						</p>

						<div class="flex w-full items-center gap-3">
							<button
								type="button"
								disabled={deletingSessionId === item.sessionId}
								onclick={() => goto(
									`/game?sessionId=${item.sessionId}&adventureId=${item.adventureId}&continue=1`
								)}
								class="flex-1 bg-city-green text-[#F5F2EA] py-4 rounded-lg font-black uppercase text-sm tracking-widest shadow-md hover:bg-[#005c34] transition-colors"
							>
								Folytatás
							</button>
							<button
								type="button"
								disabled={deletingSessionId !== null}
								onclick={() => saveToDelete = item}
								class="w-11 h-11 shrink-0 flex items-center justify-center rounded-xl text-red-500 hover:bg-white/10 active:scale-95 disabled:opacity-50"
								aria-label="Mentés törlése"
							>
								<TrashBinOutline class="w-6 h-6" />
							</button>
						</div>
					</article>
				{/each}
			{/if}
		</div>
	</section>

	<footer class="mt-16 text-left pb-10">
		<button
			onclick={() => goto('/search?q=&type=adventure')}
			class="group flex items-center gap-2 text-[#2F5D50] text-xs font-black uppercase tracking-widest"
		>
			<span class="border-b-2 border-[#2F5D50] pb-1">Összes kaland</span>
		</button>
	</footer>

	{#if saveToDelete}
		<ConfirmDialog
			title="Biztosan törlöd?"
			description={`A(z) „${saveToDelete.title || 'Ismeretlen kaland'}” kaland mentett állása végleg törlődik.`}
			confirmLabel="Törlés"
			onCancel={() => saveToDelete = null}
			onConfirm={deleteSave}
		/>
	{/if}

</section>

<style>
    .label-city {
        @apply text-[11px] font-black uppercase tracking-[0.3em] text-[#2F5D50] opacity-40;
    }

    :global(a) {
        text-decoration: none;
        color: inherit;
    }
</style>
