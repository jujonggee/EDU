'use strict';

(() => {
    const panel = document.querySelector('[data-passkey-panel]');
    if (!panel) return;

    const status = panel.querySelector('[data-passkey-status]');
    const registration = panel.querySelector('[data-passkey-registration]');
    const login = panel.querySelector('[data-passkey-action="login"]');
    const csrf = document.querySelector('meta[name="csrf-token"]').content;

    function message(text) {
        status.textContent = text;
        status.hidden = !text;
    }

    async function post(url, body) {
        const headers = { 'X-CSRF-TOKEN': csrf, Accept: 'application/json' };
        if (body && !(body instanceof URLSearchParams)) {
            headers['Content-Type'] = 'application/json';
            body = JSON.stringify(body);
        }
        const response = await fetch(url, { method: 'POST', headers, body, redirect: 'error' });
        if (!response.ok) throw new Error('Passkey request failed');
        return response.status === 204 ? null : response.json();
    }

    function fromBase64(value) {
        const binary = atob(value.replace(/-/g, '+').replace(/_/g, '/'));
        return Uint8Array.from(binary, char => char.charCodeAt(0));
    }

    function toBase64(value) {
        if (value == null) return null;
        const bytes = Array.from(new Uint8Array(value), byte => String.fromCharCode(byte));
        return btoa(bytes.join('')).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
    }

    function requestOptions(options, creating) {
        const parse = creating ? PublicKeyCredential.parseCreationOptionsFromJSON : PublicKeyCredential.parseRequestOptionsFromJSON;
        if (parse) return parse.call(PublicKeyCredential, options);
        options.challenge = fromBase64(options.challenge);
        if (creating) options.user.id = fromBase64(options.user.id);
        for (const item of options.excludeCredentials ?? options.allowCredentials ?? []) {
            item.id = fromBase64(item.id);
        }
        return options;
    }

    function serialize(credential, creating) {
        const response = credential.response;
        const fields = creating ? {
            attestationObject: toBase64(response.attestationObject),
            transports: response.getTransports?.() ?? []
        } : {
            authenticatorData: toBase64(response.authenticatorData),
            signature: toBase64(response.signature),
            userHandle: toBase64(response.userHandle)
        };
        return {
            id: credential.id,
            rawId: toBase64(credential.rawId),
            type: credential.type,
            authenticatorAttachment: credential.authenticatorAttachment,
            clientExtensionResults: credential.getClientExtensionResults(),
            response: { clientDataJSON: toBase64(response.clientDataJSON), ...fields }
        };
    }

    async function run(button, body) {
        button.disabled = true;
        message('');
        const creating = button.dataset.passkeyAction === 'register';
        const submit = new URL(button.dataset.submit, window.location.href);
        if (!creating && document.querySelector('input[name="remember-me"]').checked) {
            submit.searchParams.set('remember-me', 'true');
        }
        try {
            const options = await post(button.dataset.options, body);
            const publicKey = requestOptions(options, creating);
            const credential = creating ? await navigator.credentials.create({ publicKey })
                : await navigator.credentials.get({ publicKey });
            const result = await post(submit, serialize(credential, creating));
            if (creating) window.location.reload();
            else window.location.assign(result.redirect);
        } catch (error) {
            if (error.name === 'NotAllowedError') message('기기 인증이 취소되었거나 사용할 수 있는 패스키가 없습니다.');
            else if (creating) message('현재 비밀번호와 기기의 패스키 등록 상태를 확인해 주세요.');
            else message('패스키로 로그인할 수 없습니다. 등록한 기기를 확인하거나 비밀번호로 로그인해 주세요.');
        } finally {
            button.disabled = false;
        }
    }

    for (const button of panel.querySelectorAll('[data-passkey-action="delete"]')) {
        button.addEventListener('click', async () => {
            if (!window.confirm('이 패스키를 삭제할까요?')) return;
            button.disabled = true;
            try {
                await post(button.dataset.submit, new URLSearchParams({ credential: button.dataset.credential }));
                window.location.reload();
            } catch {
                message('패스키를 삭제할 수 없습니다. 다시 시도해 주세요.');
                button.disabled = false;
            }
        });
    }

    if (!window.isSecureContext || !window.PublicKeyCredential || !navigator.credentials) {
        if (registration) message('이 브라우저에서는 패스키를 등록할 수 없습니다.');
        return;
    }
    if (login) {
        login.hidden = false;
        login.addEventListener('click', () => run(login));
    }
    if (registration) {
        const button = registration.querySelector('[data-passkey-action="register"]');
        button.disabled = false;
        registration.addEventListener('submit', event => {
            event.preventDefault();
            const password = registration.elements.password;
            const body = new URLSearchParams({ password: password.value });
            password.value = '';
            run(button, body);
        });
    }
})();
