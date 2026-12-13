<script lang="ts">
    import "../app.css";
    import { missing } from '$lib/missing.svelte';

    import NotificationBell from '$lib/components/NotificationBell.svelte';
    import Avatar from '$lib/components/Avatar.svelte';
    import {
        HomeOutline,
        MapPinSolid,
        PlusOutline,
        StarOutline,
        PlayOutline,
        UserSettingsOutline,
        ArrowRightToBracketOutline
    } from "flowbite-svelte-icons";
    import { page } from '$app/stores';
    import { onMount } from "svelte";
    import { afterNavigate, goto } from '$app/navigation';
    import { auth } from "$lib/auth.svelte";


    let { children } = $props();
    let profilePictureUrl = $state<string | null>(null);
    let notificationCount = $state<number | null>(null);

    async function loadNavbarProfile(token: string, signal: AbortSignal) {
        try {
            const response = await fetch('https://api.zsomborszintai.com/profile/me', {
                headers: { Authorization: `Bearer ${token}` },
                signal
            });
            if (!response.ok) return;

            const profile = await response.json();
            if (signal.aborted) return;

            profilePictureUrl = profile.profilePictureUrl ?? null;
            notificationCount = Number.isSafeInteger(profile.notification_count) && profile.notification_count >= 0
                ? profile.notification_count
                : null;
        } catch (error) {
            if (!signal.aborted) console.error('Profile fetch failed', error);
        }
    }

    const activePath = $derived($page.url.pathname);
    const hideNavbarPaths = ['/login', '/register', '/'];
    const showNavbar = $derived(!hideNavbarPaths.includes(activePath));
    const isGame = $derived(activePath === '/game' || activePath === '/game/navigation');
    let lastSettingsExit = $state<URL>();
    let content = $state<HTMLElement>();

    export const snapshot = {
        capture: () => content?.scrollTop ?? 0,
        restore: (top: number) => content?.scrollTo({ top, behavior: 'instant' })
    };

    $effect(() => {
        if (!missing.message) return;
        const timer = setTimeout(() => missing.message = '', 5000);
        return () => clearTimeout(timer);
    });

    afterNavigate(({ from, to, type }) => {
        if (from && type !== 'popstate' && from.url.pathname !== to?.url.pathname && !to?.url.hash) {
            content?.scrollTo({ top: 0, behavior: 'instant' });
        }
        missing.canGoBack = !!from && type !== 'popstate' && window.history.length > 1;
        if (from?.url.pathname === '/settings') lastSettingsExit = to?.url;
    });

    $effect(() => {
        const token = auth.token;
        void lastSettingsExit;
        if (showNavbar && !auth.loading && auth.authenticated && token) {
            const controller = new AbortController();
            void loadNavbarProfile(token, controller.signal);
            return () => controller.abort();
        }
    });

    onMount(async () => {
        await auth.init($page.url.pathname !== '/');
    });

    $effect(() => {
        if (activePath !== '/' && !auth.loading && !auth.error && !auth.authenticated) {
            void auth.login();
        }
    });

    async function handleLogout() {
        await auth.logout();
        goto('/');
    }
</script>

{#if missing.message}
    <div role="alert" class="fixed top-6 left-1/2 z-[9999] -translate-x-1/2 rounded-xl bg-red-500 px-4 py-3 text-center text-white shadow-lg">
        {missing.message}
    </div>
{/if}

<svelte:head>
    <title>CityScape</title>
</svelte:head>

{#if activePath === '/'}
    {@render children()}
{:else if auth.loading}

<main class="flex items-center justify-center min-h-screen">
    <p>Authenticating...</p>
</main>

{:else if auth.error}

<main class="flex items-center justify-center min-h-screen">
    <p class="text-red-500">{auth.error}</p>
</main>

{:else if auth.authenticated}

<div class="flex flex-col bg-[#F5F2EA] {showNavbar ? 'fixed inset-0 overflow-hidden' : 'min-h-screen'}">
    
    {#if showNavbar}
        <header inert={isGame} class="app-bar fixed top-0 left-0 w-full h-12 sm:h-16 bg-[#2F5D50] text-[#F5F2EA] flex items-center justify-between px-4 sm:px-6 z-50 shadow-sm">
            <a aria-label="Beállítások" href="/settings" class="flex size-11 items-center justify-center">
                <UserSettingsOutline class="size-[1.375rem] sm:size-7 cursor-pointer" />
            </a>
            <h1 class="text-lg sm:text-2xl font-bold tracking-[0.2em] font-josefin">CityScape</h1>
            <span class="flex items-center gap-1 sm:gap-3">
                <NotificationBell bind:unreadCount={notificationCount} />
                 <button
                   onclick={handleLogout}
                   class="flex min-h-11 min-w-11 items-center justify-center hover:text-red-400 transition-colors"
                   title="Kijelentkezés"
                 >
                     <ArrowRightToBracketOutline class="size-[1.375rem] sm:size-7" />
                 </button>
            </span>
        </header>
    {/if}

    <main bind:this={content} class="min-h-0 flex-1 w-full {isGame ? 'game-view overflow-hidden' : showNavbar ? 'page-content overflow-y-auto overscroll-contain pt-14 pb-14 sm:pt-20 sm:pb-20' : ''}">
        {@render children()}
    </main>

    {#if showNavbar}
        <nav inert={isGame} class="app-bar fixed bottom-0 left-0 w-full h-12 sm:h-16 bg-[#2F5D50] border-t border-white/10 z-50 flex items-center justify-around sm:px-2">
            
            <a aria-label="Kezdőlap" href="/dashboard" class="flex flex-col items-center justify-center w-full h-full transition-colors">
                <HomeOutline class="size-[1.375rem] sm:size-7 {activePath === '/dashboard' ? 'text-white' : 'text-white/50'}" />
            </a>
            
            <a aria-label="Térkép" href="/map" class="flex flex-col items-center justify-center w-full h-full border-l border-white/10">
                <MapPinSolid class="size-[1.375rem] sm:size-7 {activePath === '/map' ? 'text-white' : 'text-white/50'}" />
            </a>
            
            <a aria-label="Kalandjaim" href="/adventures" class="flex flex-col items-center justify-center w-full h-full border-l border-white/10">
                <PlusOutline class="size-[1.375rem] sm:size-7 {activePath.startsWith('/adventures') ? 'text-white' : 'text-white/50'}" />
            </a>
            
            <a aria-label="Teljesített kalandok" href="/completed-adventures" class="flex flex-col items-center justify-center w-full h-full border-l border-white/10">
                <StarOutline class="size-[1.375rem] sm:size-7 text-white/50" />
            </a>
            
            <a aria-label="Játék folytatása" href="/play" class="flex flex-col items-center justify-center w-full h-full border-l border-white/10">
                <PlayOutline class="size-[1.375rem] sm:size-7 text-white/50" />
            </a>

            <a aria-label="Profil" href="/profile/user/{auth.username || 'me'}"
               class="flex flex-col items-center justify-center w-full h-full border-l border-white/10">
                <Avatar
                    src={profilePictureUrl}
                    alt=""
                    httpsOnly
                    class="size-[1.375rem] sm:size-7 rounded-full object-cover ring-2 {activePath.startsWith('/profile') ? 'ring-white' : 'ring-white/30'}"
                />
            </a>

        </nav>
    {/if}

</div>

{/if}

<style>
    :global(body[style*="overflow: hidden"]) .page-content { overflow: hidden; }

    header.app-bar[inert] { transform: translateY(calc(-100% - 8px)); }
    nav.app-bar[inert] { transform: translateY(100%); }

    @media (prefers-reduced-motion: no-preference) {
        .app-bar { transition: transform 550ms cubic-bezier(.4, 0, .2, 1); }
        .game-view { animation: enter-game 650ms ease-out; }
    }

    @keyframes enter-game {
        from { opacity: .35; transform: scale(1.04); }
        to { opacity: 1; transform: scale(1); }
    }
</style>
