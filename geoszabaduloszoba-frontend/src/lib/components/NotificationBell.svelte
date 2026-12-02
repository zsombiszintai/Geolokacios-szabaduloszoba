<script lang="ts">
    import { BellOutline, CloseOutline } from 'flowbite-svelte-icons';
    import { auth } from '$lib/auth.svelte';

    type SocialNotificationType = 'ADVENTURE_LIKED' | 'ADVENTURE_RATED' | 'LIST_CREATED' | 'ADVENTURE_PUBLISHED' | 'USER_FOLLOWED';
    type ReportNotificationType = 'REPORT_CONFIRMED' | 'REPORT_DISMISSED' | 'REPORT_OBSOLETE';
    type NotificationType = SocialNotificationType | ReportNotificationType;
    type Notification = {
        id: number;
        type: NotificationType;
        actorUsername: string | null;
        subjectTitle?: string | null;
        createdAt: string;
        readAt: string | null;
    };
    type Inbox = { items: Notification[]; nextBefore: number | null; unreadCount: number };

    let { unreadCount = $bindable(null) }: { unreadCount: number | null } = $props();
    let open = $state(false);
    let busy = $state(false);
    let error = $state('');
    let items = $state<Notification[]>([]);
    let nextBefore = $state<number | null>(null);
    let bell: HTMLButtonElement;

    const messages: Record<SocialNotificationType, string> = {
        ADVENTURE_LIKED: 'kedvelte a kalandodat.',
        ADVENTURE_RATED: 'értékelte a kalandodat.',
        LIST_CREATED: 'létrehozott egy listát.',
        ADVENTURE_PUBLISHED: 'közzétett egy kalandot.',
        USER_FOLLOWED: 'bekövetett téged.'
    };
    const reportMessages: Record<ReportNotificationType, string> = {
        REPORT_CONFIRMED: 'A jelentésedben jelzett problémát igazoltuk, és a kalandot levettük a nyilvános listáról.',
        REPORT_DISMISSED: 'Lezártuk a jelentésedet. A jelzett problémát nem tudtuk igazolni.',
        REPORT_OBSOLETE: 'A jelentésedet lezártuk, mert a kaland megváltozott vagy már nem nyilvános.'
    };

    function isReportOutcome(type: NotificationType): type is ReportNotificationType {
        return type in reportMessages;
    }
    const dateFormat = new Intl.DateTimeFormat('hu-HU', { dateStyle: 'short', timeStyle: 'short' });

    async function request(path = '', method = 'GET') {
        const response = await fetch(`https://api.zsomborszintai.com/notifications${path}`, {
            method,
            headers: { Authorization: `Bearer ${auth.token}` }
        });
        if (!response.ok) throw new Error('Notification request failed');
        return response.json();
    }

    async function load(before: number | null = null) {
        if (busy) return;
        busy = true;
        error = '';
        try {
            const inbox: Inbox = await request(before === null ? '' : `?before=${before}`);
            items = before === null ? inbox.items : [...items, ...inbox.items];
            nextBefore = inbox.nextBefore;
            unreadCount = inbox.unreadCount;
        } catch {
            error = 'Az értesítéseket nem sikerült betölteni.';
        } finally {
            busy = false;
        }
    }

    async function update(item: Notification, dismiss: boolean) {
        if (busy) return;
        busy = true;
        error = '';
        try {
            const result: { unreadCount: number } = await (dismiss
                ? request(`/${item.id}`, 'DELETE')
                : request(`/${item.id}/read`, 'PUT'));
            if (dismiss) {
                items = items.filter((entry) => entry.id !== item.id);
            } else {
                item.readAt = new Date().toISOString();
            }
            unreadCount = result.unreadCount;
        } catch {
            error = 'A művelet nem sikerült. Próbáld újra.';
        } finally {
            busy = false;
        }
    }

    function close() {
        open = false;
        bell.focus();
    }
</script>

<svelte:window onkeydown={(event) => { if (open && event.key === 'Escape') close(); }} />

<button
    bind:this={bell}
    type="button"
    aria-label={unreadCount ? `Értesítések, ${unreadCount} olvasatlan` : 'Értesítések'}
    aria-expanded={open}
    aria-controls="notification-inbox"
    class="relative inline-flex rounded p-1 hover:bg-white/10"
    onclick={() => {
        open = !open;
        if (open) void load();
    }}
>
    <BellOutline class="h-7 w-7" aria-hidden="true" />
    {#if unreadCount !== null && unreadCount > 0}
        <span aria-hidden="true" class="absolute -right-1 -top-1 min-w-5 rounded-full bg-red-600 px-1 text-center text-xs font-semibold leading-5 text-white">
            {unreadCount}
        </span>
    {/if}
</button>

<section
    id="notification-inbox"
    aria-labelledby="notification-heading"
    hidden={!open}
    class="absolute right-3 top-full mt-2 max-h-[min(65vh,32rem)] w-[calc(100vw-1.5rem)] max-w-sm overflow-auto rounded-xl border border-stone-200 bg-white text-stone-900 shadow-lg"
>
    <div class="sticky top-0 flex items-center justify-between border-b border-stone-200 bg-white px-4 py-3">
        <h2 id="notification-heading" class="font-semibold">Értesítések</h2>
        <button type="button" onclick={close} aria-label="Értesítések bezárása" class="rounded p-1 hover:bg-stone-100">
            <CloseOutline class="h-5 w-5" aria-hidden="true" />
        </button>
    </div>
    {#if error}
        <p role="alert" class="px-4 pt-3 text-sm text-red-700">{error}</p>
        <button type="button" onclick={() => load()} disabled={busy} class="px-4 py-2 text-sm underline">Lista frissítése</button>
    {/if}
    {#if items.length > 0}
        <ul class="divide-y divide-stone-100">
            {#each items as item (item.id)}
                <li class="flex items-start gap-2 px-4 py-3 {item.readAt ? '' : 'bg-emerald-50'}">
                    <div class="min-w-0 flex-1">
                        <p class="break-words text-sm">
                            {#if isReportOutcome(item.type)}
                                {#if item.subjectTitle}<strong class="block">{item.subjectTitle}</strong>{/if}
                                {reportMessages[item.type]}
                            {:else}
                                <strong>{item.actorUsername || 'Egy felhasználó'}</strong>
                                {messages[item.type]}
                            {/if}
                        </p>
                        <time datetime={item.createdAt} class="text-xs text-stone-600">{dateFormat.format(new Date(item.createdAt))}</time>
                        {#if !item.readAt}
                            <button type="button" onclick={() => update(item, false)} disabled={busy} class="mt-2 block text-xs font-medium text-emerald-800 underline disabled:opacity-50">
                                Megjelölés olvasottként
                            </button>
                        {/if}
                    </div>
                    <button type="button" onclick={() => update(item, true)} disabled={busy} aria-label="Értesítés elrejtése" class="shrink-0 rounded p-1 text-stone-700 enabled:hover:bg-stone-100 disabled:opacity-50">
                        <CloseOutline class="h-5 w-5" aria-hidden="true" />
                    </button>
                </li>
            {/each}
        </ul>
    {:else if busy}
        <p role="status" class="p-4 text-sm text-stone-600">Betöltés…</p>
    {:else if !error && nextBefore === null}
        <p class="p-4 text-sm text-stone-600">Nincsenek értesítéseid.</p>
    {/if}
    {#if nextBefore !== null}
        <button type="button" onclick={() => load(nextBefore)} disabled={busy} class="w-full border-t border-stone-200 px-4 py-3 text-sm font-medium text-emerald-800 hover:bg-stone-50 disabled:opacity-50">
            Korábbi értesítések
        </button>
    {/if}
</section>
