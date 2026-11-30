<script lang="ts">
    import "../app.css";
    import Avatar from '$lib/components/Avatar.svelte';
    import {
        HomeOutline,
        MapPinSolid,
        PlusOutline,
        StarOutline,
        PlayOutline,
        BellOutline,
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
    let lastSettingsExit = $state<URL>();

    afterNavigate(({ from, to }) => {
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

<div class="flex flex-col min-h-screen bg-[#F5F2EA]">
    
    {#if showNavbar}
        <header class="fixed top-0 left-0 w-full h-16 bg-[#2F5D50] text-[#F5F2EA] flex items-center justify-between px-6 z-50 shadow-md">
            <a aria-label="Beállítások" href="/settings">
                <UserSettingsOutline class="w-7 h-7 cursor-pointer" />
            </a>
            <h1 class="text-2xl font-bold tracking-[0.2em] font-josefin">CityScape</h1>
            <span class="flex items-center gap-3">
                <span
                    role="img"
                    aria-label={notificationCount === null ? 'Értesítések' : `${notificationCount} olvasatlan értesítés`}
                    class="relative inline-flex"
                >
                    <BellOutline class="h-7 w-7" aria-hidden="true" />
                    {#if notificationCount !== null}
                        <span aria-hidden="true" class="absolute -right-2 -top-2 min-w-5 rounded-full bg-red-600 px-1 text-center text-xs font-semibold leading-5 text-white">
                            {notificationCount}
                        </span>
                    {/if}
                </span>
                 <button
                   onclick={handleLogout}
                   class="flex items-center justify-center hover:text-red-400 transition-colors"
                   title="Kijelentkezés"
                 >
                     <ArrowRightToBracketOutline class="w-7 h-7" />
                 </button>
            </span>
        </header>
    {/if}

    <main class="flex-grow w-full {showNavbar ? 'pt-20 pb-20' : ''}">
        {@render children()}
    </main>

    {#if showNavbar}
        <nav class="fixed bottom-0 left-0 w-full h-16 bg-[#2F5D50] border-t border-white/10 z-50 flex items-center justify-around px-2">
            
            <a aria-label="Kezdőlap" href="/dashboard" class="flex flex-col items-center justify-center w-full h-full transition-colors">
                <HomeOutline class="w-7 h-7 {activePath === '/dashboard' ? 'text-white' : 'text-white/50'}" />
            </a>
            
            <a aria-label="Térkép" href="/map" class="flex flex-col items-center justify-center w-full h-full border-l border-white/10">
                <MapPinSolid class="w-7 h-7 {activePath === '/map' ? 'text-white' : 'text-white/50'}" />
            </a>
            
            <a aria-label="Kalandjaim" href="/adventures" class="flex flex-col items-center justify-center w-full h-full border-l border-white/10">
                <PlusOutline class="w-7 h-7 {activePath.startsWith('/adventures') ? 'text-white' : 'text-white/50'}" />
            </a>
            
            <a aria-label="Teljesített kalandok" href="/completed-adventures" class="flex flex-col items-center justify-center w-full h-full border-l border-white/10">
                <StarOutline class="w-7 h-7 text-white/50" />
            </a>
            
            <a aria-label="Játék folytatása" href="/play" class="flex flex-col items-center justify-center w-full h-full border-l border-white/10">
                <PlayOutline class="w-7 h-7 text-white/50" />
            </a>

            <a aria-label="Profil" href="/profile/user/{auth.username || 'me'}"
               class="flex flex-col items-center justify-center w-full h-full border-l border-white/10">
                <Avatar
                    src={profilePictureUrl}
                    alt=""
                    httpsOnly
                    class="h-7 w-7 rounded-full object-cover ring-2 {activePath.startsWith('/profile') ? 'ring-white' : 'ring-white/30'}"
                />
            </a>

        </nav>
    {/if}

</div>

{/if}
