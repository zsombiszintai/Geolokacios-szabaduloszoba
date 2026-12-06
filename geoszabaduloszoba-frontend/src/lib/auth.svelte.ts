import keycloak from '../config/keycloak.config';
import { replaceState } from '$app/navigation';

let authenticated = $state(false);
let loading = $state(true);
let error = $state<string | null>(null);

async function init(requireLogin = true) {
	try {
		authenticated = await keycloak.init({
			onLoad: requireLogin ? 'login-required' : 'check-sso',
			checkLoginIframe: false,
			adapter: 'default',
			redirectUri: window.location.origin + window.location.pathname
		});

		const originalReplaceState = window.history.replaceState;
		window.history.replaceState = (data, unused, url) => {
			if (url) {
				replaceState(url.toString(), data || {});
			} else {
				originalReplaceState.apply(window.history, [data, unused, url]);
			}
		};
	} catch (e) {
		error = e instanceof Error ? e.message : 'Authentication failed';
	} finally {
		loading = false;
	}
}

function logout() {
    keycloak.logout();
}

export const auth = {
    get authenticated() { return authenticated; },
    get loading() { return loading; },
    get error() { return error; },
		get token(): string | undefined { return keycloak.token; },
		get subject(): string | undefined { return keycloak.tokenParsed?.sub; },
		get username() { return keycloak.tokenParsed?.preferred_username as string | undefined; },
    get fullName() { return keycloak.tokenParsed?.name as string | undefined; },
    init,
    accountDeleted: () => {
        keycloak.clearSession();
        window.location.replace('/');
    },
    login: () => keycloak.login(),
    register: () => keycloak.register(),
    logout
};
