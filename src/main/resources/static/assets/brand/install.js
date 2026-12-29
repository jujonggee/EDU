'use strict';

(() => {
    const panel = document.querySelector('[data-home-install]');
    if (!panel) return;

    const button = panel.querySelector('[data-install-button]');
    const standalone = window.matchMedia('(display-mode: standalone)');
    let prompt;

    function dismissWhenInstalled() {
        if (standalone.matches || navigator.standalone === true) panel.hidden = true;
    }

    dismissWhenInstalled();
    standalone.addEventListener?.('change', dismissWhenInstalled);

    window.addEventListener('beforeinstallprompt', event => {
        if (panel.hidden) return;
        event.preventDefault();
        prompt = event;
        button.hidden = false;
    });

    button.addEventListener('click', async () => {
        if (!prompt) return;
        const request = prompt;
        prompt = null;
        button.hidden = true;
        try {
            const choice = await request.prompt();
            if (choice.outcome === 'accepted') panel.hidden = true;
        } catch {
            // The browser's menu remains available for manual installation.
        }
    });

    window.addEventListener('appinstalled', () => { panel.hidden = true; });
})();
