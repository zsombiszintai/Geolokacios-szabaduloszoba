<script lang="ts">
	import { StarSolid, UserCircleSolid } from 'flowbite-svelte-icons';

	type Review = {
		authorName: string | null;
		reviewedAt: string;
		rating: number;
		reviewText: string | null;
	};

	let { reviews }: { reviews?: Review[] | null } = $props();
</script>

<section class="space-y-4">
	<h2 class="text-[10px] font-black uppercase tracking-widest text-[#2F5D50] opacity-40">
		Legutóbbi vélemények
	</h2>

	{#if reviews && reviews.length > 0}
		<div class="space-y-4">
			{#each reviews as review}
				<article class="bg-city-brown px-5 py-6 rounded-2xl shadow-sm border border-[#2F5D50]/5">
					<header class="flex justify-between items-start mb-3">
						<div class="flex items-center gap-3">
							<span class="block p-2 rounded-xl">
								<UserCircleSolid class="w-6 h-6 text-city-cream" />
							</span>
							<span class="flex flex-col">
								<span class="font-bold text-city-cream text-sm">{review.authorName || 'Törölt felhasználó'}</span>
								<span class="text-[10px] font-bold text-city-cream opacity-60 uppercase">
									{new Date(review.reviewedAt).toLocaleDateString('hu-HU')}
								</span>
							</span>
						</div>

						<span class="flex bg-city-brown px-2 py-1 rounded-lg gap-0.5">
							{#each Array(5) as _, i}
								<StarSolid class="w-3 h-3 {i < review.rating ? 'text-yellow-400' : 'text-gray-300'}" />
							{/each}
						</span>
					</header>

					{#if review.reviewText}
						<p class="text-sm text-city-cream italic leading-relaxed border-l-2 border-[#8D7462]/40 pl-3">
							"{review.reviewText}"
						</p>
					{/if}
				</article>
			{/each}
		</div>
	{:else}
		<div class="bg-white/40 border-2 border-dashed border-[#2F5D50]/10 rounded-3xl p-10 text-center">
			<p class="text-[#2F5D50] opacity-40 font-bold italic text-sm">Még nincsenek vélemények...</p>
		</div>
	{/if}
</section>
