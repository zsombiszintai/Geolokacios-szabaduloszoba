<script lang="ts">
	import { auth } from '$lib/auth.svelte';

	let { adventureId }: { adventureId: number } = $props();

	let open = $state(false);
	let category = $state('');
	let details = $state('');
	let sending = $state(false);
	let submitted = $state(false);
	let error = $state('');

	async function send(event: SubmitEvent) {
		event.preventDefault();
		if (sending || !auth.token || !category || (category === 'OTHER' && !details.trim())) return;

		sending = true;
		error = '';
		try {
			const response = await fetch(
				`https://api.zsomborszintai.com/api/adventures/${adventureId}/reports`,
				{
					method: 'POST',
					headers: {
						Authorization: `Bearer ${auth.token}`,
						'Content-Type': 'application/json'
					},
					body: JSON.stringify({ category, details: details.trim() })
				}
			);
			if (!response.ok) {
				error = response.status === 404
					? 'A kaland már nem nyilvános.'
					: 'A jelentést nem sikerült elküldeni. Próbáld újra.';
				return;
			}
			submitted = true;
			open = false;
		} catch {
			error = 'A jelentést nem sikerült elküldeni. Próbáld újra.';
		} finally {
			sending = false;
		}
	}
</script>

{#if auth.token}
	<div class="mt-4 text-sm text-[#2F5D50]">
		{#if submitted}
			<p role="status">A jelentést elküldtük ellenőrzésre.</p>
		{:else}
			<button
				type="button"
				class="rounded-lg px-3 py-2 font-semibold underline"
				aria-expanded={open}
				disabled={sending}
				onclick={() => (open = !open)}
			>
				{open ? 'Jelentés bezárása' : 'Kaland jelentése'}
			</button>
			{#if open}
				<form class="mt-2 grid gap-3 rounded-xl bg-white p-4" onsubmit={send}>
					<label class="grid gap-1">
						A jelentés oka
						<select class="rounded-lg border border-[#2F5D50]/30 p-2" bind:value={category} required>
							<option value="" disabled>Válassz okot</option>
							<option value="PROFANITY">Trágár vagy sértő tartalom</option>
							<option value="SPAM">Spam vagy reklám</option>
							<option value="UNCLEAR">Érthetetlen vagy hiányos feladvány</option>
							<option value="OTHER">Egyéb</option>
						</select>
					</label>
					<label class="grid gap-1">
						{category === 'OTHER' ? 'A probléma leírása' : 'A probléma leírása (opcionális)'}
						<textarea
							class="rounded-lg border border-[#2F5D50]/30 p-2"
							bind:value={details}
							rows="3"
							maxlength={1000}
							required={category === 'OTHER'}
						></textarea>
					</label>
					{#if error}
						<p role="alert" class="text-red-700">{error}</p>
					{/if}
					<button
						type="submit"
						class="justify-self-start rounded-lg bg-[#2F5D50] px-4 py-2 font-semibold text-white disabled:opacity-50"
						disabled={sending || !category || (category === 'OTHER' && !details.trim())}
					>
						{sending ? 'Küldés…' : 'Jelentés küldése'}
					</button>
				</form>
			{/if}
		{/if}
	</div>
{/if}
