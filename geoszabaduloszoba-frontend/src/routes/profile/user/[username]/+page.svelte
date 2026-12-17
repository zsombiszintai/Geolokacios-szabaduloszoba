<script lang="ts">
	import Avatar from '$lib/components/Avatar.svelte';
	import LoadingState from '$lib/components/LoadingState.svelte';
	import { auth } from '$lib/auth.svelte.js';
	import { untrack } from 'svelte';
	import { page } from '$app/state';
	import { ChevronRightOutline } from 'flowbite-svelte-icons';

	let stats = $state<any>(null);
	let loading = $state(true);
	let isFollowing = $state(false);
	let followLoading = $state(false);

	let profileError = $state('');
	import { reportMissing } from '$lib/missing.svelte';
	import BackButton from '$lib/components/BackButton.svelte';
	let profileRequestId = 0;
	const points = $derived(Math.max(0, Number(stats?.points) || 0));
	const pointStep = 10;
	const level = $derived(Math.floor(points / pointStep) + 1);
	const nextPointGoal = $derived((Math.floor(points / pointStep) + 1) * pointStep);
	const pointProgress = $derived((points % pointStep) / pointStep * 100);
	const formatPoints = (value: number) => value.toLocaleString('hu-HU');

	const usernameParam = $derived(page?.params?.username || null);
	const isOwnProfile = $derived(
		!usernameParam ||
		usernameParam === 'me' ||
		(stats && auth.username && stats.username === auth.username)
	);
	async function checkFollowStatus(signal: AbortSignal) {
		followLoading = true;
		try {
			const res = await fetch(`https://api.zsomborszintai.com/follows/is-following/${stats.id}`, {
				signal,
				headers: { 'Authorization': `Bearer ${auth.token}` }
			});
			if (res.ok) {
				const following = await res.json();
				if (!signal.aborted) isFollowing = following;
			}
		} catch (err) {
			if (signal.aborted) return;
			console.error("Hiba a követési állapot lekérdezésekor:", err);
		} finally {
			if (!signal.aborted) followLoading = false;
		}
	}

	async function fetchProfile() {
		const requestId = ++profileRequestId;
		const token = auth.token;
		const username = usernameParam;

		stats = null;
		followLoading = false;
		profileError = '';
		isFollowing = false;

		if (!token) {
			loading = false;
			profileError = 'A profil megtekintéséhez jelentkezz be.';
			return;
		}

		loading = true;

		const baseUrl = 'https://api.zsomborszintai.com/profile';
		const url = !username || username === 'me'
			? `${baseUrl}/me`
			: `${baseUrl}/user/${encodeURIComponent(username)}`;

		try {
			const res = await fetch(url, {
				headers: { Authorization: `Bearer ${token}` }
			});

			if (requestId !== profileRequestId) return;
			if (res.status === 404) {
				reportMissing('felhasználó');
				return;
			}
			if (!res.ok) throw new Error(`A profil betöltése sikertelen (HTTP ${res.status}).`);

			const data = await res.json();

			if (requestId !== profileRequestId) return;

			if (!data) {
				throw new Error('A szerver nem adott vissza profiladatokat.');
			}

			stats = data;
		} catch (error) {
			if (requestId !== profileRequestId) return;

			profileError = error instanceof Error
				? error.message
				: 'A profil betöltése sikertelen.';

			console.error('Profilbetöltési hiba:', error);
		} finally {
			if (requestId === profileRequestId) {
				loading = false;
			}
		}
	}

	$effect(() => {
		auth.token;
		usernameParam;

		untrack(() => {
			void fetchProfile();
		});
		return () => { profileRequestId++; };
	});

	$effect(() => {
		if (stats?.id && !isOwnProfile) {
			const controller = new AbortController();
			void checkFollowStatus(controller.signal);
			return () => controller.abort();
		}
	});

	async function toggleFollow() {
		if (!stats?.id || followLoading) return;
		followLoading = true;

		const requestId = profileRequestId;
		const method = isFollowing ? 'DELETE' : 'POST';
		try {
			const res = await fetch(`https://api.zsomborszintai.com/follows/${stats.id}`, {
				method,
				headers: { 'Authorization': `Bearer ${auth.token}` }
			});

			if (requestId === profileRequestId && res.ok) {
				isFollowing = !isFollowing;
			}
		} finally {
			if (requestId === profileRequestId) followLoading = false;
		}
	}
</script>

<section class="bg-[#F5F2EA] font-josefin px-4 pt-6 sm:px-6">
	{#if loading}
		<LoadingState message="Profil betöltése..." class="h-[60vh]" large />
	{:else if profileError}
		<div class="flex flex-col justify-center items-center h-[60vh] gap-4 text-center">
			<p class="font-bold text-[#2F5D50]" role="alert">
				{profileError}
			</p>

			<button
				onclick={() => fetchProfile()}
				class="bg-[#2F5D50] text-white px-6 py-3 rounded-xl font-bold"
			>
				Újrapróbálás
			</button>
		</div>
	{:else if stats}

		<BackButton />

		<section class="flex flex-col items-center text-center mb-5">
			<div class="relative mb-3">
				<span class="w-[5.5rem] h-[5.5rem] bg-white rounded-full border-4 border-[#2F5D50]/10 shadow-md flex items-center justify-center overflow-hidden">
					<Avatar src={stats.profilePictureUrl} alt="Profilkép" httpsOnly />
				</span>
			</div>

			<h1 class="text-2xl font-black text-[#2F5D50] tracking-tight mb-1">{stats.username}</h1>

			{#if !isOwnProfile}
				<button
					onclick={toggleFollow}
					disabled={followLoading}
					class="mt-2 min-h-11 px-5 py-2 rounded-xl font-black text-xs transition-all active:scale-95 uppercase tracking-widest {isFollowing ? 'bg-white text-[#8D7462] border-2 border-[#8D7462]/20' : 'bg-[#2F5D50] text-white shadow-lg'}"
				>
					{followLoading ? '...' : (isFollowing ? 'Kikövetés' : 'Követés')}
				</button>
			{/if}
		</section>

		<section class="bg-white/60 backdrop-blur-sm p-6 rounded-2xl border border-[#2F5D50]/5 shadow-sm mb-5 relative overflow-hidden">
			<span aria-hidden="true" class="absolute top-0 left-0 w-1 h-full bg-[#8D7462]"></span>
			<h2 class="mb-2 text-xs font-bold uppercase tracking-wide text-city-brown">Bemutatkozás</h2>
			<p class="text-[#2F5D50] text-sm font-medium italic leading-relaxed">
				{stats.profileDescription || "Leírás..."}
			</p>
		</section>

		<section aria-labelledby="points-heading" class="bg-white/80 p-6 rounded-2xl border border-[#2F5D50]/10 shadow-sm mb-5">
			<div class="flex flex-wrap items-center justify-between gap-3 mb-2">
				<h2 id="points-heading" class="text-base font-black text-[#2F5D50]">{formatPoints(level)}. szint</h2>
				<p class="text-2xl font-black text-[#2F5D50]">{formatPoints(points)} <span class="text-sm font-bold">pont</span></p>
			</div>
			<div
				role="progressbar"
				aria-valuemin={nextPointGoal - pointStep}
				aria-valuemax={nextPointGoal}
				aria-valuenow={points}
				class="h-2 rounded-full bg-[#2F5D50]/10 overflow-hidden"
			>
				<div class="h-full rounded-full bg-[#2F5D50]" style:width={`${pointProgress}%`}></div>
			</div>
		</section>

		<nav class="space-y-2">
			<h2 class="ml-1 mb-3 text-xs font-bold uppercase tracking-wide text-city-brown">Statisztikák</h2>
			{#each [
				{ label: 'Lejátszott kalandok', key: 'completed-adventure', count: stats.completedCount, color: 'bg-city-brown/90' },
				{ label: 'Saját kalandok', key: 'created', count: stats.ownedCount, color: 'bg-city-brown/90' },
				{ label: 'Saját listák', key: 'lists', count: stats.listCount, color: 'bg-city-brown/90' },
				{ label: 'Értékelt kalandok', key: 'rated', count: stats.ratedCount, color: 'bg-city-brown/90' },
				{ label: 'Vélemények', key: 'reviewed', count: stats.reviewsCount, color: 'bg-city-brown/90' },
				{ label: 'Követők', key: 'followers', count: stats.followerCount, color: 'bg-city-brown/90' },
				{ label: 'Követés', key: 'following', count: stats.followingCount, color: 'bg-city-brown/90' }
			] as item}
				<a
					href={isOwnProfile
    			 		? `/profile/list/${item.key}`
     					: `/profile/list/${item.key}?username=${encodeURIComponent(stats.username)}`}
					class="flex items-center justify-between min-h-14 px-5 py-3 rounded-xl border border-[#2F5D50]/5 shadow-sm transition-all active:scale-[0.98] {item.color === 'bg-white' ? 'bg-white/80' : item.color + ' text-white'}"
				>
					<span class="font-bold uppercase tracking-wider text-sm {item.color === 'bg-white' ? 'text-[#2F5D50]' : 'text-[#F5F2EA]'}">{item.label}</span>
					<span class="flex items-center gap-3">
						<span class="text-lg font-black">{item.count || 0}</span>
						<ChevronRightOutline class="w-5 h-5 opacity-40" />
					</span>
				</a>
			{/each}
			{#if isOwnProfile}
				<a
					href="/profile/list/likes"
					class="flex items-center justify-between rounded-2xl border border-[#2F5D50]/5 bg-city-brown/90 min-h-14 px-5 py-3 text-[#F5F2EA] shadow-sm transition-all active:scale-[0.98]"
				>
					<span class="text-sm font-bold uppercase tracking-wider">Kedvelések</span>
					<ChevronRightOutline class="size-5 opacity-40" aria-hidden="true" />
				</a>
			{/if}
		</nav>
	{/if}
</section>
