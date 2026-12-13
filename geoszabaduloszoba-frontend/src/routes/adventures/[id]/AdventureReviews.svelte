<script lang="ts">
	import { StarSolid } from 'flowbite-svelte-icons';
	import Avatar from '$lib/components/Avatar.svelte';

	type Review = {
		authorName: string | null;
		authorProfilePictureUrl: string | null;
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
				{@const author = review.authorName}
				<article class="relative bg-city-brown px-2 py-2 rounded-2xl shadow-sm border border-[#2F5D50]/5">
					<header class="flex justify-between items-start mb-3">
						<div class="flex items-center gap-3">
							<Avatar
								src={review.authorProfilePictureUrl}
								alt=""
								class="size-10 shrink-0 rounded-full object-cover"
							/>
							<span class="flex flex-col">
								<span class="font-bold text-city-cream text-sm">
									{#if author && !['Ismeretlen', 'Törölt felhasználó'].includes(author)}
										<a
											href={`/profile/user/${encodeURIComponent(author)}`}
											class="hover:underline after:absolute after:inset-0 after:rounded-2xl focus-visible:after:ring-2 focus-visible:after:ring-city-cream"
										>{author}</a>
									{:else}
										{author || 'Ismeretlen szerző'}
									{/if}
								</span>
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
