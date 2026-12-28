'use strict';

const backButtons = document.querySelectorAll('[data-back]');
if (backButtons.length) {
    const navigation = window.navigation;
    const canGoBack = () => navigation?.canGoBack ?? history.length > 1;
    function updateBackButtons() {
        const available = canGoBack();
        for (const button of backButtons) button.hidden = !available;
    }

    for (const button of backButtons) {
        button.addEventListener('click', () => {
            if (!canGoBack()) return;
            if (navigation) navigation.back();
            else history.back();
        });
    }
    updateBackButtons();
    window.addEventListener('pageshow', updateBackButtons);
    window.addEventListener('popstate', updateBackButtons);
    navigation?.addEventListener('currententrychange', updateBackButtons);
}

const mobileMenu = document.querySelector('.mobile-menu');
if (mobileMenu) {
    document.addEventListener('click', event => {
        if (mobileMenu.open && !mobileMenu.contains(event.target)) mobileMenu.open = false;
    });
    document.addEventListener('keydown', event => {
        if (event.key === 'Escape' && mobileMenu.open) {
            mobileMenu.open = false;
            mobileMenu.querySelector('summary').focus();
        }
    });
}

