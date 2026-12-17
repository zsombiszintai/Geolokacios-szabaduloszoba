import type Keycloak from 'keycloak-js';
import type { KeycloakInitOptions } from 'keycloak-js';

let realKeycloak: Keycloak | null = null;

const keycloak = {
	async init(options: KeycloakInitOptions, onTokenChange: (token?: string) => void) {
		if (typeof window !== 'undefined') {
			if (!realKeycloak) {
				const KeycloakModule = await import('keycloak-js');
				const Keycloak = KeycloakModule.default || KeycloakModule;

				const keycloakUrl = 'https://auth.zsomborszintai.com';

				realKeycloak = new Keycloak({
					url: keycloakUrl,
					realm: 'cityscape-realm',
					clientId: 'cityscape-frontend'
				});
			}
			realKeycloak.onAuthRefreshSuccess = () => onTokenChange(realKeycloak?.token);
			realKeycloak.onAuthLogout = () => onTokenChange(undefined);
			const authenticated = await realKeycloak.init(options);
			onTokenChange(realKeycloak.token);
			return authenticated;
		}
		return false;
	},
	logout() {
		if (realKeycloak) {
			realKeycloak.logout();
		}
	},

	clearSession() {
		realKeycloak?.clearToken();
	},
	login() {
		return realKeycloak?.login({ redirectUri: window.location.origin + '/dashboard' });
	},
	register() {
		return realKeycloak?.register({ redirectUri: window.location.origin + '/dashboard' });
	},
	get tokenParsed() {
		return realKeycloak?.tokenParsed;
	}
};

export default keycloak;
