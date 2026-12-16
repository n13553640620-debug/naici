const STORAGE_KEY = 'naici_state_v1';
const DEFAULT_STATE = {
    coins: 0,
    petExp: 0,
    petLevel: 1,
    wins: 0,
    learned: 0,
    streak: 0,
    milk: 0,
    lastCheckin: '',
    selectedLevel: 4
};

const FAMILY = [
    {name: '奶蛋', img: 'pet_egg.png', level: 1},
    {name: '小奶蛙', img: 'pet_baby.png', level: 2},
    {name: '奶蛙', img: 'pet_frog.png', level: 3},
    {name: '奶鼠', img: 'pet_mouse.png', level: 5},
    {name: '奶鸡', img: 'pet_chicken.png', level: 6},
    {name: '奶猫', img: 'pet_cat.png', level: 8},
    {name: '奶粉', img: 'pet_pink.png', level: 9},
    {name: '奶兔', img: 'pet_rabbit.png', level: 10},
    {name: '奶鱼', img: 'pet_fish.png', level: 12},
    {name: '奶茶', img: 'pet_tea.png', level: 13},
    {name: '奶瓶', img: 'pet_bottle.png', level: 15}
];

const TYPE_LABELS = {
    EN_TO_CN: '看词选义',
    CN_TO_EN: '看义选词',
    CLOZE: '选词填空',
    SPELL: '拼写单词',
    LISTEN: '听音选词'
};

let state = {...DEFAULT_STATE};
let wordBank = null;
let screen = 'home';
let lessonProgress = 0;
let battleHp = 3;
let enemyHp = 3;
let lessonQuestion = null;
let battleQuestion = null;
let currentQuestion = null;
let pendingLaugh = false;
let recentWords = [];
let toastTimer = null;

const mainEl = document.getElementById('main');
const navButtons = Array.from(document.querySelectorAll('#nav button'));
const toastEl = document.getElementById('toast');
const modalEl = document.getElementById('modal');
const modalImg = document.getElementById('modalImg');

/* ---------------- storage ---------------- */
function loadState() {
    try {
        const raw = localStorage.getItem(STORAGE_KEY);
        if (raw) {
            state = {...DEFAULT_STATE, ...JSON.parse(raw)};
        }
    } catch (e) {
        state = {...DEFAULT_STATE};
    }
    if (typeof state.petLevel !== 'number' || !isFinite(state.petLevel)) {
        state.petLevel = 1 + Math.floor((state.petExp || 0) / 10);
    }
    if (state.petLevel < 1) state.petLevel = 1;
    if (![4, 6, 0].includes(state.selectedLevel)) state.selectedLevel = 4;
    ['coins', 'petExp', 'petLevel', 'wins', 'learned', 'streak', 'milk'].forEach(key => {
        if (typeof state[key] !== 'number' || !isFinite(state[key])) {
            state[key] = DEFAULT_STATE[key];
        }
    });
}

function saveState() {
    try {
        localStorage.setItem(STORAGE_KEY, JSON.stringify(state));
    } catch (e) {
        // ignore
    }
}

/* ---------------- helpers ---------------- */
function esc(value) {
    return String(value == null ? '' : value).replace(/[&<>"']/g, ch => ({
        '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;'
    })[ch]);
}

function shuffle(list) {
    for (let i = list.length - 1; i > 0; i--) {
        const j = Math.floor(Math.random() * (i + 1));
        [list[i], list[j]] = [list[j], list[i]];
    }
    return list;
}

function dateStr(date) {
    const y = date.getFullYear();
    const m = String(date.getMonth() + 1).padStart(2, '0');
    const d = String(date.getDate()).padStart(2, '0');
    return `${y}-${m}-${d}`;
}

function todayStr() {
    return dateStr(new Date());
}

function yesterdayStr() {
    return dateStr(new Date(Date.now() - 86400000));
}

function levelName(level) {
    if (level === 6) return 'CET-6';
    if (level === 0) return '混合';
    return 'CET-4';
}

function levelDotsHtml() {
    return `<div class="chips">${[[4, 'CET-4'], [6, 'CET-6'], [0, '混合']].map(([value, label]) =>
        `<button type="button" class="chip${state.selectedLevel === value ? ' active' : ''}" data-level="${value}">${label}</button>`
    ).join('')}</div>`;
}

function toast(message, long) {
    toastEl.textContent = message;
    toastEl.classList.add('show');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => toastEl.classList.remove('show'), long ? 2600 : 1600);
}

function petLevel() {
    return state.petLevel;
}

function canLevelUp() {
    return state.petExp >= state.petLevel * 10;
}

function unlockedCount() {
    const level = state.petLevel;
    let count = 0;
    for (const member of FAMILY) {
        if (level >= member.level) count++;
    }
    return count;
}

function fullCollection() {
    return unlockedCount() >= FAMILY.length;
}

function currentMember() {
    const index = Math.max(0, Math.min(FAMILY.length, unlockedCount()) - 1);
    return FAMILY[index];
}

function currentPetName() {
    return fullCollection() ? '奶蛙家族' : currentMember().name;
}

function currentPetImg() {
    return fullCollection() ? 'pet_family.png' : currentMember().img;
}

function nextUnlockText() {
    const unlocked = unlockedCount();
    if (unlocked >= FAMILY.length) return '🎉 奶蛙家族已全收集';
    const next = FAMILY[unlocked];
    return `下一伙伴：${next.name}（Lv.${next.level} 解锁）`;
}

/* ---------------- audio ---------------- */
class WordAudio {
    constructor() {
        this.audio = new Audio();
        this.audio.preload = 'auto';
        this.audio.setAttribute('playsinline', '');
        this.queue = [];
        this.current = null;
        this.playing = false;
        this.mode = 'none';
        this.audio.addEventListener('ended', () => {
            if (this.mode === 'audio') this.finish();
        });
        this.audio.addEventListener('error', () => {
            if (this.mode === 'audio') this.fallback();
        });
    }

    url(word) {
        return 'https://dict.youdao.com/dictvoice?type=2&audio=' + encodeURIComponent(word);
    }

    playNow(word) {
        if (!word) return;
        this.stop();
        this.queue = [word];
        this.next();
    }

    enqueue(word) {
        if (!word) return;
        if (word === this.current || this.queue.includes(word)) return;
        this.queue.push(word);
        if (!this.playing) this.next();
    }

    stop() {
        this.mode = 'none';
        this.playing = false;
        this.current = null;
        this.queue = [];
        try {
            this.audio.pause();
        } catch (e) {
            // ignore
        }
        try {
            if (window.speechSynthesis) window.speechSynthesis.cancel();
        } catch (e) {
            // ignore
        }
    }

    next() {
        if (this.playing) return;
        const word = this.queue.shift();
        if (!word) {
            this.current = null;
            return;
        }
        this.current = word;
        this.playing = true;
        this.mode = 'audio';
        try {
            this.audio.src = this.url(word);
            this.audio.currentTime = 0;
            const promise = this.audio.play();
            if (promise && promise.catch) {
                promise.catch(() => {
                    if (this.mode === 'audio') this.fallback();
                });
            }
        } catch (e) {
            this.fallback();
        }
    }

    finish() {
        this.playing = false;
        this.current = null;
        this.mode = 'none';
        this.next();
    }

    fallback() {
        if (this.mode !== 'audio') return;
        this.mode = 'speech';
        try {
            if (!window.speechSynthesis) throw new Error('no speech');
            const utterance = new SpeechSynthesisUtterance(this.current || '');
            utterance.lang = 'en-US';
            utterance.rate = 0.9;
            utterance.onend = () => {
                if (this.mode === 'speech') this.finish();
            };
            utterance.onerror = () => {
                if (this.mode === 'speech') this.finish();
            };
            window.speechSynthesis.cancel();
            window.speechSynthesis.speak(utterance);
        } catch (e) {
            this.finish();
        }
    }
}

const wordAudio = new WordAudio();
const sfx = {
    correct: new Audio('assets/audio/sfx_correct.wav'),
    wrong: new Audio('assets/audio/sfx_wrong.wav'),
    laugh: new Audio('assets/audio/sfx_laugh.wav')
};
Object.values(sfx).forEach(audio => {
    audio.preload = 'auto';
});

function playSfx(name) {
    const audio = sfx[name];
    if (!audio) return;
    try {
        audio.currentTime = 0;
        const promise = audio.play();
        if (promise && promise.catch) promise.catch(() => {});
    } catch (e) {
        // ignore
    }
}

let audioUnlocked = false;
function unlockAudio() {
    if (audioUnlocked) return;
    audioUnlocked = true;
    try {
        const a = new Audio('assets/audio/sfx_correct.wav');
        a.volume = 0;
        const p = a.play();
        if (p && p.then) {
            p.then(() => a.pause()).catch(() => {});
        }
    } catch (e) {
        // ignore
    }
    try {
        if (window.speechSynthesis) {
            const u = new SpeechSynthesisUtterance(' ');
            u.volume = 0;
            window.speechSynthesis.speak(u);
        }
    } catch (e) {
        // ignore
    }
}
document.addEventListener('touchstart', unlockAudio, {once: true, passive: true});
document.addEventListener('click', unlockAudio, {once: true});

/* ---------------- word bank & questions ---------------- */
async function loadWordBank() {
    const response = await fetch('assets/cet_words.json', {cache: 'no-cache'});
    if (!response.ok) throw new Error('HTTP ' + response.status);
    const rows = await response.json();
    const cet4 = [];
    const cet6 = [];
    for (const row of rows) {
        const word = {
            word: String(row.w || '').trim(),
            phonetic: String(row.p || '').trim(),
            meaning: String(row.m || '').trim(),
            pos: String(row.pos || '').trim(),
            sentence: String(row.s || '').trim(),
            sentenceTranslation: String(row.st || '').trim(),
            level: Number(row.l || 4)
        };
        if (!word.word || !word.meaning) continue;
        if (word.level === 6) cet6.push(word);
        else cet4.push(word);
    }
    wordBank = {4: cet4, 6: cet6, 0: [...cet4, ...cet6]};
    if (!wordBank[0].length) throw new Error('词库为空');
}

function wordsFor(level) {
    if (!wordBank) return [];
    if (level === 6) return wordBank[6];
    if (level === 0) return wordBank[0];
    return wordBank[4];
}

function pickWord(pool) {
    let chosen = null;
    for (let attempt = 0; attempt < 30; attempt++) {
        const candidate = pool[Math.floor(Math.random() * pool.length)];
        if (!recentWords.includes(candidate.word.toLowerCase())) {
            chosen = candidate;
            break;
        }
    }
    if (!chosen) chosen = pool[Math.floor(Math.random() * pool.length)];
    recentWords.push(chosen.word.toLowerCase());
    if (recentWords.length > 40) recentWords.shift();
    return chosen;
}

function escapeRegExp(value) {
    return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

function containsWord(sentence, word) {
    const re = new RegExp('(^|[^A-Za-z])' + escapeRegExp(word) + '(?![A-Za-z])', 'i');
    return re.test(sentence);
}

function blankWord(sentence, word) {
    const re = new RegExp('(^|[^A-Za-z])' + escapeRegExp(word) + '(?![A-Za-z])', 'gi');
    return sentence.replace(re, (match, prefix) => prefix + '____');
}

function hasCloze(word) {
    if (!word.sentence) return false;
    if (!containsWord(word.sentence, word.word)) return false;
    return word.sentence.trim().split(/\s+/).length >= 4;
}

function maskWord(word) {
    let out = '';
    for (let i = 0; i < word.length; i++) {
        const ch = word[i];
        out += (i === 0 || !/[A-Za-z]/.test(ch)) ? ch : '_';
        if (i < word.length - 1) out += ' ';
    }
    return out;
}

function keyOf(word, byMeaning) {
    return byMeaning ? word.meaning : word.word.toLowerCase();
}

function collectDistractors(pool, correct, result, used, count, samePos, byMeaning) {
    const candidates = pool.filter(candidate => {
        if (candidate === correct) return false;
        if (samePos && correct.pos && candidate.pos !== correct.pos) return false;
        if (used.has(keyOf(candidate, byMeaning))) return false;
        return true;
    });
    shuffle(candidates);
    for (const candidate of candidates) {
        if (result.length >= count) break;
        const k = keyOf(candidate, byMeaning);
        if (!used.has(k)) {
            used.add(k);
            result.push(candidate);
        }
    }
}

function pickDistractors(pool, correct, count, samePos, byMeaning) {
    const result = [];
    const used = new Set([keyOf(correct, byMeaning)]);
    collectDistractors(pool, correct, result, used, count, samePos, byMeaning);
    if (result.length < count) {
        collectDistractors(pool, correct, result, used, count, false, byMeaning);
    }
    return result;
}

function makeChoice(type, word, pool, byMeaning, prompt, instruction) {
    const distractors = pickDistractors(pool, word, 3, true, byMeaning);
    const correct = byMeaning ? word.meaning : word.word;
    const options = [correct, ...distractors.map(d => byMeaning ? d.meaning : d.word)];
    shuffle(options);
    return {
        type,
        word,
        instruction,
        prompt,
        options,
        answerIndex: options.indexOf(correct),
        correctAnswer: correct,
        masked: '',
        autoPlayed: false
    };
}

function nextQuestion() {
    const pool = wordsFor(state.selectedLevel);
    if (!pool.length) return null;
    const word = pickWord(pool);
    const types = ['EN_TO_CN', 'EN_TO_CN', 'CN_TO_EN', 'CN_TO_EN'];
    if (hasCloze(word)) {
        types.push('CLOZE', 'CLOZE');
    }
    if (word.word.length <= 12) types.push('SPELL');
    types.push('LISTEN');
    let type = types[Math.floor(Math.random() * types.length)];

    if (type === 'CLOZE') {
        if (hasCloze(word)) {
            const blanked = blankWord(word.sentence, word.word);
            if (blanked !== word.sentence) {
                return makeChoice('CLOZE', word, pool, false, blanked, '选择最合适的单词填入空白处');
            }
        }
        type = 'EN_TO_CN';
    }
    if (type === 'CN_TO_EN') {
        return makeChoice('CN_TO_EN', word, pool, false, word.meaning, '请选择对应的英文单词');
    }
    if (type === 'SPELL') {
        return {
            type: 'SPELL',
            word,
            instruction: '根据中文和提示拼写单词',
            prompt: word.meaning,
            options: [],
            answerIndex: -1,
            correctAnswer: word.word,
            masked: maskWord(word.word),
            autoPlayed: false
        };
    }
    if (type === 'LISTEN') {
        return makeChoice('LISTEN', word, pool, false, '听发音，选择正确的单词', '点击“再听一遍”播放发音');
    }
    return makeChoice('EN_TO_CN', word, pool, true, word.word, '请选择这个单词的中文意思');
}

/* ---------------- rendering ---------------- */
function updateHeader() {
    document.getElementById('coinCount').textContent = state.coins;
}

function render() {
    updateHeader();
    navButtons.forEach(btn => btn.classList.toggle('active', btn.dataset.screen === screen));
    if (!wordBank) {
        mainEl.innerHTML = '<div class="card">正在加载词库…</div>';
        return;
    }
    if (screen === 'home') renderHome();
    else if (screen === 'lesson') renderLesson();
    else if (screen === 'pet') renderPet();
    else renderBattle();
}

function bindChips() {
    mainEl.querySelectorAll('.chip').forEach(chip => {
        chip.addEventListener('click', () => {
            const value = Number(chip.dataset.level);
            if (state.selectedLevel === value) return;
            state.selectedLevel = value;
            lessonProgress = 0;
            battleHp = 3;
            enemyHp = 3;
            lessonQuestion = null;
            battleQuestion = null;
            currentQuestion = null;
            wordAudio.stop();
            saveState();
            render();
        });
    });
}

function renderHome() {
    const checked = todayStr() === state.lastCheckin;
    const bank4 = wordBank[4].length;
    const bank6 = wordBank[6].length;
    mainEl.innerHTML = `
        <div class="label-title">晨光营地</div>
        <div class="subtitle">每天学一点，陪奶蛙家族一起成长</div>
        <div class="scene"><img class="pet-img" src="assets/images/${currentPetImg()}" alt=""></div>
        <div class="card">当前伙伴 ${esc(currentPetName())}　图鉴 ${unlockedCount()} / ${FAMILY.length}</div>
        <div class="card">野生蛙奶 ${state.milk} 瓶　每天打卡可领 1 瓶</div>
        <div class="card">词库 CET-4 ${bank4} 词　CET-6 ${bank6} 词</div>
        <div class="card">答对次数 ${state.learned}　连续打卡 ${state.streak} 天　对战胜利 ${state.wins}</div>
        <button type="button" class="btn orange" id="checkinBtn">${checked ? '今天已打卡' : '领取今日打卡奖励  +1 野生蛙奶'}</button>
        ${canLevelUp() ? '<button type="button" class="btn green" id="goUpgradeBtn">奶蛙可以升级啦！去升级</button>' : ''}
        <button type="button" class="btn green" id="startBtn">开始单词冒险</button>
        <div class="source">词库：KyleBing/english-vocabulary · BSD-3-Clause<br>宠物：TarelX/Milk-Frog · huangkiki/Dexlab</div>
    `;
    document.getElementById('checkinBtn').addEventListener('click', checkIn);
    const upgradeBtn = document.getElementById('goUpgradeBtn');
    if (upgradeBtn) {
        upgradeBtn.addEventListener('click', () => {
            screen = 'pet';
            render();
        });
    }
    document.getElementById('startBtn').addEventListener('click', () => {
        screen = 'lesson';
        lessonQuestion = null;
        currentQuestion = null;
        render();
    });
}

function questionHtml(q) {
    const tag = `<div class="q-type">${TYPE_LABELS[q.type] || ''}</div>`;
    if (q.type === 'SPELL') {
        const phonetic = q.word.phonetic ? `<div class="mask-line">${esc(q.word.phonetic)}</div>` : '';
        return tag + `
            <div class="prompt-card meaning-large">${esc(q.prompt)}</div>
            ${phonetic}
            <div class="mask-line mask">${esc(q.masked)}</div>
            <button type="button" class="btn orange" data-audio>🔊 听发音</button>
            <input class="spell-input" id="spellInput" autocomplete="off" autocapitalize="off" autocorrect="off" spellcheck="false" placeholder="输入英文单词">
            <button type="button" class="btn green" id="submitBtn">提交答案</button>
            <button type="button" class="btn-link" id="skipBtn">不会，显示答案</button>
        `;
    }
    let promptHtml = '';
    if (q.type === 'EN_TO_CN') {
        const phonetic = q.word.phonetic ? `<div class="phonetic">${esc(q.word.phonetic)}</div>` : '';
        promptHtml = `<div class="prompt-card word-large">${esc(q.word.word)}</div>${phonetic}<button type="button" class="btn orange" data-audio>🔊 播放发音</button>`;
    } else if (q.type === 'CN_TO_EN') {
        promptHtml = `<div class="prompt-card meaning-large">${esc(q.prompt)}</div><button type="button" class="btn orange" data-audio>🔊 听发音（提示）</button>`;
    } else if (q.type === 'CLOZE') {
        promptHtml = `<div class="prompt-card sentence">${esc(q.prompt)}</div><button type="button" class="btn orange" data-audio>🔊 听发音（提示）</button>`;
    } else if (q.type === 'LISTEN') {
        promptHtml = `<div class="prompt-card listening">🔊 听发音，选择正确的单词</div><button type="button" class="btn orange" data-audio>🔊 再听一遍</button>`;
    }
    const options = q.options.map((option, index) =>
        `<button type="button" class="btn option" data-index="${index}">${esc(option)}</button>`
    ).join('');
    return tag + promptHtml + `<div class="card instruction">${esc(q.instruction)}</div>` + options;
}

function bindQuestion(q, inBattle) {
    currentQuestion = q;
    const audioBtn = mainEl.querySelector('[data-audio]');
    if (audioBtn) {
        audioBtn.addEventListener('click', () => wordAudio.playNow(q.word.word));
    }
    if (q.type === 'SPELL') {
        const input = document.getElementById('spellInput');
        const submit = () => {
            const typed = input.value.trim();
            if (!typed) {
                toast('先输入单词');
                return;
            }
            answer(typed.toLowerCase() === q.word.word.toLowerCase(), q.word.word, inBattle);
        };
        document.getElementById('submitBtn').addEventListener('click', submit);
        input.addEventListener('keydown', event => {
            if (event.key === 'Enter') {
                event.preventDefault();
                submit();
            }
        });
        document.getElementById('skipBtn').addEventListener('click', () => {
            answer(false, q.word.word, inBattle);
        });
        if (!q.autoPlayed) {
            q.autoPlayed = true;
            wordAudio.enqueue(q.word.word);
        }
    } else {
        mainEl.querySelectorAll('.option').forEach(btn => {
            btn.addEventListener('click', () => {
                answer(Number(btn.dataset.index) === q.answerIndex, q.correctAnswer, inBattle);
            });
        });
        if (!q.autoPlayed && (q.type === 'EN_TO_CN' || q.type === 'LISTEN')) {
            q.autoPlayed = true;
            wordAudio.enqueue(q.word.word);
        }
    }
}

function renderLesson() {
    updateHeader();
    if (!lessonQuestion) lessonQuestion = nextQuestion();
    const q = lessonQuestion;
    if (!q) {
        mainEl.innerHTML = '<div class="card">词库暂时为空，请稍后再试</div>';
        return;
    }
    mainEl.innerHTML = `
        <div class="label-title">单词冒险</div>
        <div class="subtitle">四六级核心词汇 · 答对 5 题完成一轮</div>
        ${levelDotsHtml()}
        <div class="card">当前词库 ${levelName(state.selectedLevel)}　本轮进度 ${lessonProgress} / 5</div>
        ${questionHtml(q)}
    `;
    bindChips();
    bindQuestion(q, false);
}

function renderBattle() {
    updateHeader();
    if (!battleQuestion) battleQuestion = nextQuestion();
    const q = battleQuestion;
    if (!q) {
        mainEl.innerHTML = '<div class="card">词库暂时为空，请稍后再试</div>';
        return;
    }
    mainEl.innerHTML = `
        <div class="label-title">森林训练场</div>
        <div class="subtitle">答对单词攻击，答错会受到一次攻击</div>
        <div class="scene small"><img class="pet-img" src="assets/images/${currentPetImg()}" alt=""></div>
        ${levelDotsHtml()}
        <div class="card">当前词库 ${levelName(state.selectedLevel)}　${esc(currentPetName())} ${battleHp} / 3 生命　对手 ${enemyHp} / 3 生命</div>
        ${questionHtml(q)}
    `;
    bindChips();
    bindQuestion(q, true);
}

function renderPet() {
    updateHeader();
    const unlocked = unlockedCount();
    const level = state.petLevel;
    const canUpgrade = canLevelUp();
    mainEl.innerHTML = `
        <div class="label-title">奶蛙家族</div>
        <div class="subtitle">从奶蛋开始，一路收集奶蛙家族</div>
        <div class="scene"><img class="pet-img" id="petImg" src="assets/images/${currentPetImg()}" alt=""></div>
        <div class="card">当前伙伴 ${esc(currentPetName())}　等级 ${level}　成长值 ${state.petExp} / ${level * 10}${canUpgrade ? '　经验已满，可升级！' : ''}</div>
        <div class="card">${esc(nextUnlockText())}　图鉴 ${unlocked} / ${FAMILY.length}</div>
        <div class="card milk-card">
            <img src="assets/images/milk_carton.png" alt="野生蛙奶">
            <div>野生蛙奶 ${state.milk} 瓶<br><span class="small">每天打卡可领 1 瓶，喂养 +5 成长</span></div>
        </div>
        <button type="button" class="btn orange" id="feedBtn">喂野生蛙奶  -1瓶  +5成长</button>
        <button type="button" class="btn ${canUpgrade ? 'green' : 'gray'}" id="upgradeBtn">${canUpgrade ? `升级到 Lv.${level + 1}！` : `经验不足  ${state.petExp} / ${level * 10}`}</button>
        <div class="card">奶蛙家族图鉴  ${unlocked} / ${FAMILY.length}${unlocked === FAMILY.length ? '　🎉 全收集！' : ''}</div>
        <div class="grid">
            ${FAMILY.map(member => {
                const open = level >= member.level;
                return `<div class="pet-card${open ? '' : ' locked'}">
                    <img src="assets/images/${member.img}" alt="">
                    <div class="pet-name">${open ? member.name : `Lv.${member.level} 解锁`}</div>
                </div>`;
            }).join('')}
        </div>
        ${unlocked === FAMILY.length ? `
            <div class="card">🎉 奶蛙家族全收集！奖励海报已解锁，点击查看大图</div>
            <img class="poster-thumb" id="posterThumb" src="assets/images/reward_poster.jpg" alt="奶蛙家族奖励海报">
        ` : ''}
    `;
    document.getElementById('feedBtn').addEventListener('click', feedPet);
    document.getElementById('upgradeBtn').addEventListener('click', upgradePet);
    const poster = document.getElementById('posterThumb');
    if (poster) {
        poster.addEventListener('click', showPoster);
    }
    if (pendingLaugh) {
        pendingLaugh = false;
        const img = document.getElementById('petImg');
        if (img) {
            img.classList.add('laugh');
            setTimeout(() => {
                if (img.isConnected) img.classList.remove('laugh');
            }, 3100);
        }
    }
}

/* ---------------- actions ---------------- */
function checkIn() {
    const today = todayStr();
    if (state.lastCheckin === today) {
        toast('明天再来吧');
        return;
    }
    state.streak = state.lastCheckin === yesterdayStr() ? state.streak + 1 : 1;
    state.lastCheckin = today;
    state.milk++;
    saveState();
    toast('获得 1 瓶野生蛙奶');
    render();
}

function feedPet() {
    if (state.milk <= 0) {
        toast('没有野生蛙奶，先去打卡领一瓶吧');
        return;
    }
    state.milk--;
    state.petExp += 5;
    saveState();
    toast(canLevelUp() ? '成长 +5，可以升级啦！' : '成长 +5');
    render();
}

function upgradePet() {
    if (!canLevelUp()) {
        toast('经验还不够，继续学习或喂养吧');
        return;
    }
    const before = unlockedCount();
    state.petLevel++;
    saveState();
    const after = unlockedCount();
    let message = `升级到 Lv.${state.petLevel}！`;
    if (after > before) {
        message = after >= FAMILY.length
            ? '🎉 奶蛙家族全收集！'
            : `升级到 Lv.${state.petLevel}！解锁 ${FAMILY[after - 1].name}`;
    }
    pendingLaugh = true;
    playSfx('laugh');
    render();
    toast(message, true);
}

function answer(correct, correctAnswer, inBattle) {
    if (correct) {
        state.coins += 3;
        state.learned++;
        state.petExp++;
        if (inBattle) enemyHp--;
        else lessonProgress++;
        playSfx('correct');
        let message = '答对了！+3 金币';
        if (canLevelUp()) message += '　经验已满，可升级！';
        toast(message);
    } else {
        if (inBattle) battleHp--;
        playSfx('wrong');
        toast('正确答案是：' + correctAnswer);
    }
    if (inBattle && enemyHp <= 0) {
        state.wins++;
        state.coins += 20;
        battleHp = 3;
        enemyHp = 3;
        toast('战斗胜利！+20 金币', true);
    } else if (inBattle && battleHp <= 0) {
        battleHp = 3;
        enemyHp = 3;
        toast('这次没赢，再试一次！', true);
    } else if (!inBattle && lessonProgress >= 5) {
        state.coins += 20;
        lessonProgress = 0;
        toast('闯关完成！+20 金币', true);
    }
    if (currentQuestion) {
        wordAudio.playNow(currentQuestion.word.word);
    }
    saveState();
    currentQuestion = null;
    if (inBattle) {
        battleQuestion = null;
        renderBattle();
    } else {
        lessonQuestion = null;
        renderLesson();
    }
}

function showPoster() {
    modalImg.src = 'assets/images/reward_poster.jpg';
    modalEl.classList.remove('hidden');
}

/* ---------------- boot ---------------- */
navButtons.forEach(btn => {
    btn.addEventListener('click', () => {
        const target = btn.dataset.screen;
        if (screen === target) return;
        screen = target;
        wordAudio.stop();
        currentQuestion = null;
        if (target === 'lesson') lessonQuestion = null;
        if (target === 'battle') battleQuestion = null;
        render();
    });
});

modalEl.addEventListener('click', () => {
    modalEl.classList.add('hidden');
});

loadState();
render();
loadWordBank().then(() => {
    render();
}).catch(error => {
    mainEl.innerHTML = `<div class="card">词库加载失败：${esc(error.message)}<br>请通过本地服务器或 HTTPS 打开本页面。</div>`;
});

if ('serviceWorker' in navigator) {
    window.addEventListener('load', () => {
        navigator.serviceWorker.register('sw.js').catch(() => {});
    });
}
