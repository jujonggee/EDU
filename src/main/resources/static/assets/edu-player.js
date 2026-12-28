'use strict';

const lesson = document.querySelector('[data-learning-text]');
const read = document.querySelector('[data-read-lesson]');
const stop = document.querySelector('[data-stop-reading]');
if (lesson && read && stop && window.speechSynthesis) {
    const synthesis = window.speechSynthesis;
    const localVoice = () => synthesis.getVoices().find(voice => voice.localService && /^ko(?:-|$)/i.test(voice.lang));
    const updateButtons = () => { read.hidden = stop.hidden = !localVoice(); };
    read.addEventListener('click', () => {
        const voice = localVoice();
        if (!voice) return;
        synthesis.cancel();
        const parts = lesson.textContent.match(/[^.!?。\n]{1,160}[.!?。]?/g) ?? [];
        for (const part of parts) {
            const utterance = new SpeechSynthesisUtterance(part);
            utterance.voice = voice;
            utterance.lang = voice.lang;
            synthesis.speak(utterance);
        }
    });
    stop.addEventListener('click', () => synthesis.cancel());
    window.addEventListener('pagehide', () => synthesis.cancel());
    synthesis.addEventListener('voiceschanged', updateButtons);
    updateButtons();
}