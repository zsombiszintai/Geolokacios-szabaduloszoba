<script lang="ts">
	import BackButton from '$lib/components/BackButton.svelte';
	import Avatar from '$lib/components/Avatar.svelte';
	import { translateDifficulty } from '$lib/i18n/difficulty';
	import { auth } from '$lib/auth.svelte.js';
	import { page } from '$app/state';
	import LikedItems from './LikedItems.svelte';
	import { goto } from '$app/navigation';
	import { ChevronRightOutline, StarSolid } from 'flowbite-svelte-icons';

	let items = $state<any[]>([]);
	let loading = $state(true);
	let listError = $state('');
	let retry = $state(0);

	const type = $derived(page.params.type ?? '');

	const titles: Record<string, string> = {
		'completed-adventure': 'Lejátszott kalandok',
		'created': 'Saját kalandok',
		'lists': 'Saját listák',
		'likes': 'Kedvelések',
		'rated': 'Értékelt kalandok',
		'reviewed': 'Vélemények',
		'followers': 'Követők',
		'following': 'Követés'
	};

	async function fetchListData(signal: AbortSignal) {
		if (!auth.token) {
			loading = false;
			listError = 'A lista megtekintéséhez jelentkezz be.';
			return;
		}

		loading = true;
		listError = '';
		items = [];

		const usernameParam = page.url.searchParams.get('username');
		const url = new URL(
			`/profile/list/${encodeURIComponent(type)}`,
			'https://api.zsomborszintai.com'
		);

		if (usernameParam) {
			url.searchParams.set('username', usernameParam);
		}

		try {
			const res = await fetch(url, {
				signal,
				headers: {
					Authorization: `Bearer ${auth.token}`,
					Accept: 'application/json'
				}
			});

			if (!res.ok) {
				throw new Error(`A lista betöltése sikertelen (HTTP ${res.status}).`);
			}

			const contentType = res.headers.get('content-type') || '';

			if (!contentType.includes('application/json')) {
				throw new Error('A szerver JSON helyett más formátumú választ adott.');
			}

			const data = await res.json();

			if (!Array.isArray(data)) {
				throw new Error('A szerver nem listát adott vissza.');
			}

			if (!signal.aborted) items = data;
		} catch (error) {
			if (signal.aborted) return;
			listError = error instanceof Error
				? error.message
				: 'A lista betöltése sikertelen.';

			console.error('Hiba a lista betöltésekor:', error);
		} finally {
			if (!signal.aborted) loading = false;
		}
	}

	$effect(() => {
		if (type === 'likes') return;
		retry;
		const controller = new AbortController();
		void fetchListData(controller.signal);
		return () => controller.abort();
	});
</script>

<svelte:head>
	<title>{titles[type] || 'Lista'} | CityScape</title>
</svelte:head>

<section class="bg-[#F5F2EA] font-josefin px-4 pt-4 sm:px-6">
	<BackButton label="Vissza a profilra" boxed />

	<header class="mb-5">
		<h2 class="text-2xl font-black text-[#2F5D50] leading-none uppercase tracking-tighter">
			{titles[type] || 'Lista'}
		</h2>
		<span aria-hidden="true" class="block w-10 h-1 bg-[#8D7462] mt-2 rounded-full"></span>
	</header>

	{#if type === 'likes'}
		<LikedItems />
	{:else}
	<div class="space-y-2.5">
		{#if loading}
			<div class="text-center py-20">
				<p class="text-[#2F5D50] opacity-40 font-bold animate-pulse uppercase tracking-widest text-xs">Adatok gyűjtése...</p>
			</div>
		{:else if listError}
			<div class="bg-white/60 rounded-3xl p-6 text-center">
				<p class="font-bold text-[#2F5D50]" role="alert">
					{listError}
				</p>
				<button
					onclick={() => retry += 1}
					class="mt-4 bg-[#2F5D50] text-white px-5 py-3 rounded-xl"
				>
					Újrapróbálás
				</button>
			</div>
		{:else if items.length === 0}
			<div class="bg-white/40 border-2 border-dashed border-[#2F5D50]/10 rounded-3xl p-12 text-center">
				<p class="text-[#2F5D50] opacity-40 font-bold italic">Itt még nincs semmi látnivaló.</p>
			</div>
		{:else}
			{#each items as item}
				<article class="bg-white p-3 rounded-2xl shadow-sm border border-[#2F5D50]/5 transition-all active:scale-[0.98]">
					{#if type === 'lists'}
						<a href={`/list/${item.id}`} class="flex items-center gap-4 text-left">
							<div class="flex-1 min-w-0">
								<h3 class="font-black text-[#2F5D50] text-base leading-tight">{item.title}</h3>
								{#if item.description}
									<p class="mt-2 text-sm text-[#8D7462] line-clamp-2">{item.description}</p>
								{/if}
								<p class="mt-2 text-xs font-bold text-[#8D7462]">{item.adventureIds.length} kaland</p>
							</div>
							<ChevronRightOutline class="w-5 h-5 text-[#2F5D50] opacity-40" />
						</a>
					{:else if item.username}
						<button
							class="flex items-center gap-4 w-full text-left"
							onclick={() => goto(`/profile/user/${item.username}`)}
						>
							<span class="w-11 h-11 shrink-0 bg-[#8D7462]/10 rounded-full flex items-center justify-center overflow-hidden border-2 border-[#F5F2EA]">
								<Avatar src={item.profilePictureUrl} alt="avatar" />
							</span>
							<span class="flex-1">
								<span class="font-black text-[#2F5D50] text-sm block break-all">{item.username}</span>
								<span class="text-xs text-[#8D7462] font-medium line-clamp-1 italic">
                  {item.description || 'Leírás...'}
                </span>
							</span>
							<ChevronRightOutline class="w-5 h-5 text-[#2F5D50] opacity-20" />
						</button>
					{:else}
						<div class="flex flex-col gap-1.5">
							<header class="flex justify-between items-start">
								<h3 class="font-black text-[#2F5D50] text-base leading-tight flex-1 mr-4">{item.title}</h3>
								{#if item.difficulty}
                  <span class="text-[10px] font-black px-2.5 py-1 bg-[#775D4D] text-[#F5F2EA] rounded-lg uppercase tracking-tighter shadow-sm">
                    {translateDifficulty(item.difficulty)}
                  </span>
								{/if}
							</header>
							{#if type === "rated"}
								<span class="flex items-center gap-2">
									<span class="text-sm font-bold text-[#2F5D50]">{item.rating} / 5</span>
									<StarSolid class="w-4 h-4 text-yellow-400" />
								</span>
							{/if}
							<button
								onclick={() => goto(`/adventures/${type === 'rated' ? item.adventureId : item.id}`)}
								class="mt-2 text-[11px] font-black text-[#8D7462] uppercase tracking-widest flex items-center gap-1 group"
							>
								Részletek megnyitása <ChevronRightOutline class="w-3 h-3 group-hover:translate-x-1 transition-transform" />
							</button>
						</div>
					{/if}
				</article>
			{/each}
		{/if}
	</div>
	{/if}
</section>
