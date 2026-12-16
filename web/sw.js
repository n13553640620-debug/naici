const CACHE_NAME = 'naici-web-v2';
const ASSETS = [
    './',
    './index.html',
    './styles.css',
    './app.js',
    './manifest.webmanifest',
    './assets/cet_words.json',
    './assets/images/app_background.jpg',
    './assets/images/reward_poster.jpg',
    './assets/images/scene_bg.jpg',
    './assets/images/milk_carton.png',
    './assets/images/icon-192.png',
    './assets/images/icon-512.png',
    './assets/images/apple-touch-icon.png',
    './assets/images/pet_egg.png',
    './assets/images/pet_baby.png',
    './assets/images/pet_frog.png',
    './assets/images/pet_mouse.png',
    './assets/images/pet_chicken.png',
    './assets/images/pet_cat.png',
    './assets/images/pet_pink.png',
    './assets/images/pet_rabbit.png',
    './assets/images/pet_fish.png',
    './assets/images/pet_tea.png',
    './assets/images/pet_bottle.png',
    './assets/images/pet_family.png',
    './assets/audio/sfx_correct.wav',
    './assets/audio/sfx_wrong.wav',
    './assets/audio/sfx_laugh.wav'
];

self.addEventListener('install', event => {
    event.waitUntil(
        caches.open(CACHE_NAME)
            .then(cache => cache.addAll(ASSETS))
            .then(() => self.skipWaiting())
    );
});

self.addEventListener('activate', event => {
    event.waitUntil(
        caches.keys()
            .then(keys => Promise.all(
                keys.filter(key => key !== CACHE_NAME).map(key => caches.delete(key))
            ))
            .then(() => self.clients.claim())
    );
});

self.addEventListener('fetch', event => {
    const request = event.request;
    if (request.method !== 'GET') return;
    const url = new URL(request.url);
    if (url.origin !== self.location.origin) return;
    event.respondWith(
        caches.match(request).then(hit => {
            if (hit) return hit;
            return fetch(request).then(response => {
                if (response && response.status === 200) {
                    const copy = response.clone();
                    caches.open(CACHE_NAME).then(cache => cache.put(request, copy));
                }
                return response;
            }).catch(() => {
                if (request.mode === 'navigate') {
                    return caches.match('./index.html');
                }
            });
        })
    );
});
