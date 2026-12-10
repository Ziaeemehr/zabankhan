const icons = {
  book: '<path d="M12 6.5c-2-2-5.3-2.5-9-1.6v13.6c3.7-.9 7-.4 9 1.6 2-2 5.3-2.5 9-1.6V4.9c-3.7-.9-7-.4-9 1.6Zm0 0v13.6"/>',
  sound: '<path d="M3 9h4l5-4v14l-5-4H3zm12-.5a5 5 0 0 1 0 7m2.8-9.5a8.5 8.5 0 0 1 0 12"/>',
  spark: '<path d="M12 2c1.4 6 4 8.6 10 10-6 1.4-8.6 4-10 10-1.4-6-4-8.6-10-10 6-1.4 8.6-4 10-10Z"/>',
  map: '<path d="m3 6 6-3 6 3 6-3v15l-6 3-6-3-6 3zm6-3v15m6-12v15"/>',
  reset: '<path d="M3 11a9 9 0 1 1 2.6 7.4M3 5v6h6"/>',
  check: '<path d="m5 12 4 4L19 6"/>',
  cross: '<path d="m6 6 12 12M18 6 6 18"/>',
  lock: '<rect x="5" y="10" width="14" height="11" rx="3"/><path d="M8 10V7a4 4 0 0 1 8 0v3m-4 4v3"/>',
  play: '<path d="m9 5 11 7-11 7z"/>',
  arrow: '<path d="M20 12H4m7 7-7-7 7-7"/>',
};
const icon = name => '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' + icons[name] + '</svg>';
document.querySelectorAll('[data-icon]').forEach(node => { node.innerHTML = icon(node.dataset.icon); });
const lessons = [
  { title: 'سلام و خوش‌آمدگویی', scene: 'Bonjour !', questions: [
    ['«سلام» به فرانسوی چه می‌شود؟', ['Bonjour', 'Merci', 'Pardon', 'Au revoir'], 0, '«Bonjour» برای سلام در طول روز به کار می‌رود.'],
    ['برای خداحافظی چه می‌گوییم؟', ['Merci', 'Bonjour', 'Au revoir', 'S’il vous plaît'], 2, '«Au revoir» یعنی خداحافظ.'],
  ] },
  { title: 'آشنایی در کافه', scene: 'Au café', questions: [
    ['برای سفارش یک قهوه چه می‌گویی؟', ['Un thé, merci.', 'Un café, s’il vous plaît.', 'Un verre d’eau.', 'À demain !'], 1, '«Un café, s’il vous plaît.» یعنی «یک قهوه، لطفاً.»'],
    ['«ممنون» به فرانسوی چه می‌شود؟', ['Pardon', 'Bonsoir', 'Salut', 'Merci'], 3, '«Merci» یعنی ممنون.'],
    ['برای درخواست یک چای چه می‌گویی؟', ['Un thé, s’il vous plaît.', 'Un café, merci.', 'Bonne nuit !', 'Au revoir !'], 0, '«Un thé» یعنی یک چای.'],
  ] },
  { title: 'معرفی خودم', scene: 'Salut !', questions: [
    ['چطور می‌گویی «اسم من سارا است»؟', ['Je suis à Paris.', 'Bonjour, Sara !', 'Je m’appelle Sara.', 'Merci, Sara !'], 2, '«Je m’appelle…» برای گفتن اسم به کار می‌رود.'],
    ['«حالت چطوره؟» به فرانسوی چه می‌شود؟', ['Ça va ?', 'Au revoir !', 'Merci.', 'Bonne nuit !'], 0, '«Ça va ?» یعنی حالت چطوره؟'],
  ] },
  { title: 'خداحافظی', scene: 'À bientôt !', questions: [
    ['برای گفتن «به‌زودی می‌بینمت» چه می‌گویی؟', ['Merci.', 'À bientôt !', 'Bonjour !', 'Un thé.'], 1, '«À bientôt !» یعنی «به امید دیدار به‌زودی».'],
  ] }
];
const $ = id => document.getElementById(id);
const exercise = document.querySelector('.exercise');
const scene = document.querySelector('.scene');
const reduce = matchMedia('(prefers-reduced-motion: reduce)');
const load = (name, fallback) => {
  try { return JSON.parse(localStorage.getItem('zabankhan-demo-' + name)) ?? fallback; }
  catch { return fallback; }
};
const save = (name, value) => {
  try { localStorage.setItem('zabankhan-demo-' + name, JSON.stringify(value)); } catch {}
};
const number = value => new Intl.NumberFormat('fa-IR').format(value);
// Start the sample with the café lesson so the companion is visible on first launch.
[lessons[0], lessons[1]] = [lessons[1], lessons[0]];
const companionScenes = {
  arrival: ['ورود به کافه', 'Bonjour ! Qu’est-ce que vous prenez ?', 'سلام! چه میل دارید؟'],
  'hint-1': ['سرنخ', 'Écoutez le mot après « un ».', 'به واژهٔ بعد از «un» دقت کن.'],
  'hint-2': ['سرنخ', 'Quel mot utilise-t-on pour remercier ?', 'برای تشکر از چه واژه‌ای استفاده می‌کنیم؟'],
  'hint-3': ['سرنخ', 'Cherchez le mot « thé ».', 'دنبال واژهٔ فرانسوی «چای» بگرد.'],
  farewell: ['پایان گفت‌وگو', 'Merci et à bientôt !', 'ممنون، به امید دیدار!'],
};
let sound = load('sound', true);
let motion = load('motion', true);
const canAnimate = () => motion && !reduce.matches;
let companion = load('companion', true);
let unlockAll = load('unlock-all', false);
let lesson = 0, unlocked = 0, finished = new Set(), step = 0, selected = null, result = null, summary = false, newStop = -1;
const answerAudio = { correct: new Audio('lesson-success.wav'), incorrect: new Audio('lesson-retry.wav') };
const speechAudio = new Audio();
for (const audio of Object.values(answerAudio)) audio.preload = 'auto';
let sceneKey = null;
let translation = false;

function stopSound() {
  Object.values(answerAudio).forEach(audio => {
    audio.pause();
    audio.currentTime = 0;
  });
}
function playAnswer(correct) {
  if (!sound) return;
  stopSound();
  answerAudio[correct ? 'correct' : 'incorrect'].play().catch(() => {});
}
function stopSpeech() {
  speechAudio.pause();
  $('companion-play').setAttribute('aria-pressed', false);
}
speechAudio.onended = stopSpeech;
function drawCompanion() {
  const panel = $('companion');
  const nextScene = lesson !== 0 ? null : summary ? 'farewell' : result === false ? 'hint-' + (step + 1) : step === 0 && result === null ? 'arrival' : null;
  panel.hidden = !companion || nextScene === null;
  if (nextScene === sceneKey) return;
  stopSpeech();
  sceneKey = nextScene;
  translation = false;
  $('companion-meaning').hidden = true;
  $('companion-audio-status').hidden = true;
  $('companion-translate').setAttribute('aria-expanded', false);
  panel.classList.remove('arrive');
  if (sceneKey === null) return;
  const [stage, line, meaning] = companionScenes[sceneKey];
  panel.dataset.stage = sceneKey.startsWith('hint') ? 'hint' : sceneKey;
  $('companion-stage').textContent = stage;
  $('companion-line').textContent = line;
  $('companion-meaning').textContent = meaning;
  if (canAnimate() && companion) {
    void panel.offsetWidth;
    panel.classList.add('arrive');
  }
}
$('companion-translate').onclick = () => {
  translation = !translation;
  $('companion-meaning').hidden = !translation;
  $('companion-translate').setAttribute('aria-expanded', translation);
};
$('companion-play').onclick = () => {
  if (sceneKey === null) return;
  if (!speechAudio.paused) { stopSpeech(); return; }
  const status = $('companion-audio-status');
  const clip = 'virgoul-' + sceneKey + '.mp3';
  if (!speechAudio.src.endsWith('/' + clip)) speechAudio.src = clip;
  speechAudio.currentTime = 0;
  status.hidden = true;
  $('companion-play').setAttribute('aria-pressed', true);
  speechAudio.play().catch(error => {
    if (error.name === 'AbortError') return;
    stopSpeech();
    status.textContent = 'پخش صدا در این مرورگر در دسترس نیست.';
    status.hidden = false;
  });
};
function updateSettings() {
  $('sound').setAttribute('aria-pressed', sound);
  $('motion').setAttribute('aria-pressed', motion);
  $('companion-setting').setAttribute('aria-pressed', companion);
  const animate = canAnimate();
  document.documentElement.dataset.motion = animate ? 'on' : 'off';
  if (!animate) {
    document.querySelector('.naser-celebration')?.remove();
    document.querySelectorAll('.celebrate,.enter,.new-stop,.miss,.arrive').forEach(node => node.classList.remove('celebrate','enter','new-stop','miss','arrive'));
  }
}
$('motion').onclick = () => { motion = !motion; save('motion', motion); updateSettings(); };
$('sound').onclick = () => {
  sound = !sound;
  save('sound', sound);
  updateSettings();
  if (!sound) stopSound();
};
$('companion-setting').onclick = () => {
  companion = !companion;
  save('companion', companion);
  if (!companion) stopSpeech();
  updateSettings();
  drawCompanion();
};
reduce.addEventListener('change', updateSettings);
function openLesson(index, focus = false) {
  stopSound();
  lesson = index;
  step = 0;
  selected = null;
  result = null;
  summary = false;
  newStop = -1;
  draw(true);
  if (focus) document.querySelector('.prompt h3')?.focus();
}
function drawMap() {
  $('map-progress').textContent = number(finished.size) + ' از ' + number(lessons.length) + ' درس کامل شده';
  $('route-fill').style.strokeDasharray = (unlocked / (lessons.length - 1) * 100) + ' 100';
  $('stops').innerHTML = lessons.map((item, index) => {
    const active = lesson === index;
    const complete = finished.has(index);
    const locked = !unlockAll && index > unlocked;
    const state = complete ? 'کامل شده' : locked ? 'درس بعدی' : active ? 'در حال یادگیری' : 'آمادهٔ شروع';
    return '<button type="button" class="stop ' + (active ? 'active ' : '') + (complete ? 'done ' : '') + (newStop === index && canAnimate() ? 'new-stop' : '') + '" data-lesson="' + index + '"' + (active ? ' aria-current="step"' : '') + (locked ? ' disabled' : '') + '><span class="node">' + icon(complete ? 'check' : locked ? 'lock' : 'play') + '</span><span><b>' + item.title + '</b><small>' + state + '</small></span></button>';
  }).join('');
}
$('stops').onclick = event => {
  const button = event.target.closest('button');
  if (button && !button.disabled) openLesson(Number(button.dataset.lesson), true);
};
$('reset').onclick = () => { unlocked = 0; finished = new Set(); openLesson(0, true); };
$('unlock-lessons').checked = unlockAll;
$('unlock-lessons').onchange = event => {
  unlockAll = event.target.checked;
  save('unlock-all', unlockAll);
  if (!unlockAll && lesson > unlocked) openLesson(unlocked, true);
  else drawMap();
};
function particles() {
  return '<span class="confetti" aria-hidden="true">' + [
    [-34,-30,'#8e60bf'], [38,-18,'#518e67'], [-23,31,'#e1a344'], [24,26,'#8861bd'], [9,-37,'#d59639'], [-47,6,'#518e67']
  ].map(([x,y,color]) => '<i style="--x:'+x+'px;--y:'+y+'px;--c:'+color+'"></i>').join('') + '</span>';
}
function draw(enter = false) {
  const animate = canAnimate();
  const item = lessons[lesson];
  exercise.classList.remove('enter');
  scene.classList.remove('celebrate');
  $('lesson-title').textContent = item.title;
  $('scene-caption').textContent = item.scene;
  $('step').textContent = summary ? 'پایان درس' : 'سؤال ' + number(step + 1) + ' از ' + number(item.questions.length);
  $('ticks').innerHTML = item.questions.map((_, index) => '<span class="' + (summary || index <= step ? 'filled' : '') + '"></span>').join('');
  drawMap();
  drawCompanion();
  if (summary) {
    $('practice').innerHTML = '<div class="summary '+(animate ? 'celebrate' : '')+'"><div class="big-check">' + icon('check') + '</div><h3 tabindex="-1">درس کامل شد!</h3><p>' + (lesson < lessons.length - 1 ? 'می‌توانی درس بعدی را از مسیر شروع کنی.' : 'همهٔ تمرین‌های این نمونه در دسترس‌اند.') + '</p></div>';
    $('action-area').innerHTML = '<div class="controls-row"><button class="main-button" id="advance" type="button">' + (lesson < lessons.length - 1 ? 'شروع درس بعد' : 'شروع دوبارهٔ نمونه') + icon('arrow') + '</button></div>';
    if (animate) {
      const celebration = document.createElement('img');
      celebration.className = 'naser-celebration';
      celebration.src = 'agha-naser.webp';
      celebration.alt = '';
      $('practice').querySelector('.summary').prepend(celebration);
      celebration.addEventListener('animationend', () => celebration.remove(), { once: true });
    }
    $('advance').onclick = () => { if (lesson < lessons.length - 1) openLesson(lesson + 1, true); else $('reset').click(); };
    return;
  }
  const [prompt, options, correct, explanation] = item.questions[step];
  $('practice').innerHTML = '<div class="prompt"><div><h3 tabindex="-1">' + prompt + '</h3><p class="sub">ترجمهٔ درست را انتخاب کن.</p></div></div><div class="options" dir="ltr" lang="fr">' + options.map((option, index) => {
    const chosen = selected === index;
    const status = result === true && chosen ? 'good' : result === false && chosen ? 'bad' : chosen ? 'chosen' : '';
    return '<button class="option ' + status + '" type="button" aria-pressed="' + chosen + '" data-option="' + index + '"' + (result !== null ? ' disabled' : '') + '><span>' + option + '</span><span class="radio">' + (status === 'good' ? icon('check') : status === 'bad' ? icon('cross') : '') + '</span></button>';
  }).join('') + '</div>';
  if (result === null) {
    $('action-area').innerHTML = '<div class="controls-row"><button class="main-button" id="confirm" type="button"' + (selected === null ? ' disabled' : '') + '>بررسی پاسخ' + icon('arrow') + '</button></div>';
    $('confirm').onclick = () => {
      result = selected === correct;
      draw();
      playAnswer(result);
      $('advance').focus();
    };
  } else {
    $('action-area').innerHTML = '<div class="feedback ' + (result ? 'correct' : 'incorrect') + (animate ? (result ? ' celebrate' : ' miss') : '') + '"><span class="feedback-mark">' + icon(result ? 'check' : 'cross') + '</span><div role="status"><strong>' + (result ? 'درست' : 'این گزینه درست نیست') + '</strong><small>' + (result ? explanation : 'یک بار دیگر گزینه‌ها را بررسی کن.') + '</small></div><button class="main-button" id="advance" type="button">' + (result ? (step + 1 === item.questions.length ? 'اتمام درس' : 'سؤال بعد') : 'تلاش دوباره') + icon('arrow') + '</button>' + (result && animate ? particles() : '') + '</div>' + (animate || sound ? '<button id="skip" class="skip" type="button">توقف جلوهٔ این پاسخ</button>' : '');
    if (result && animate) scene.classList.add('celebrate');
    if ($('skip')) {
      $('skip').onclick = () => {
        scene.classList.remove('celebrate');
        document.querySelector('.feedback').classList.remove('celebrate','miss');
        document.querySelector('.confetti')?.remove();
        stopSound();
        $('advance').focus();
        $('skip').remove();
      };
    }
    $('advance').onclick = () => {
      stopSound();
      if (!result) {
        result = null;
        selected = null;
        draw();
        document.querySelector('.option').focus();
      } else if (step + 1 < item.questions.length) {
        step += 1;
        result = null;
        selected = null;
        draw(true);
        document.querySelector('.prompt h3').focus();
      } else {
        finished.add(lesson);
        while (unlocked < lessons.length - 1 && finished.has(unlocked)) newStop = ++unlocked;
        summary = true;
        draw();
        document.querySelector('.summary h3').focus();
      }
    };
  }
  if (enter && animate) {
    void exercise.offsetWidth;
    exercise.classList.add('enter');
  }
}
$('practice').onclick = event => {
  const button = event.target.closest('[data-option]');
  if (!button || result !== null) return;
  selected = Number(button.dataset.option);
  document.querySelectorAll('.option').forEach((option, index) => {
    option.classList.toggle('chosen', index === selected);
    option.setAttribute('aria-pressed', index === selected);
  });
  $('confirm').disabled = false;
};
updateSettings();
draw();
