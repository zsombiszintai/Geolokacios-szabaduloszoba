import { goto } from '$app/navigation';

export const missing = $state({ message: '', canGoBack: false });

export function reportMissing(item: 'felhasználó' | 'kaland' | 'lista') {
	missing.message = `A ${item} nem található.`;
	if (missing.canGoBack) {
		window.history.back();
	} else {
		void goto('/dashboard', { replaceState: true });
	}
}
