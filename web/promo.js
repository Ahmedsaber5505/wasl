(() => {
  const SCRIPT = [
    { time: "0:00 – 0:05", title: "الافتتاحية والشعار", text: "مو كل تطبيق مراسلة يستاهل وقتك وخصوصيتك… هذا وصل." },
    { time: "0:05 – 0:11", title: "واجهة عربية وتنظيم", text: "واجهة عربية متكاملة، فلاتر ذكية، ومتابعة لحظية لحالة الاتصال." },
    { time: "0:11 – 0:18", title: "أدوات الدردشة", text: "صور، فيديو، ملفات PDF، رسائل صوتية، تصويتات ومهام… كلها داخل المحادثة." },
    { time: "0:18 – 0:24", title: "إشعارات ومكالمات", text: "إشعارات بصوتها ومكالمات صوتية مباشرة توصل لك حتى والتطبيق مقفّل." },
    { time: "0:24 – 0:31", title: "خصوصية مشفّرة", text: "جهات اتصالك خاصة، مطابقة الأرقام مشفّرة بتقنية SHA-256، ورسائل مؤقتة تحفظ خصوصيتك." },
    { time: "0:31 – 0:36", title: "مزامنة لحظية", text: "تواصل من جوالك أو من متصفح الكمبيوتر بنفس الحساب ومزامنة فورية." },
    { time: "0:36 – 0:40", title: "الخاتمة", text: "وصل… تواصل أسرع، أذكى، وأكثر خصوصية. جرّبه الآن!" },
  ];

  const scenes = Array.from(document.querySelectorAll(".scene"));
  const progressHost = document.getElementById("story-progress");
  const scriptList = document.getElementById("script-list");
  const timerEl = document.getElementById("stage-timer");
  const stage = document.getElementById("cinema-stage");
  const stageLayout = document.getElementById("stage-layout");
  const btnPlay = document.getElementById("btn-play");
  const btnPrev = document.getElementById("btn-prev");
  const btnNext = document.getElementById("btn-next");
  const btnRestart = document.getElementById("btn-restart");
  const btnRatio = document.getElementById("btn-ratio");
  const btnSound = document.getElementById("btn-sound");
  const btnRecord = document.getElementById("btn-record");
  const btnExitRecord = document.getElementById("btn-exit-record");
  const hashPreview = document.getElementById("hash-preview");

  const durations = scenes.map((s) => Number(s.dataset.duration || 5000));
  const totalMs = durations.reduce((a, b) => a + b, 0);

  let current = 0;
  let elapsedInScene = 0;
  let playing = true;
  let soundOn = false;
  let lastTick = performance.now();
  let audioCtx = null;

  // Build progress segments & script items
  const fills = scenes.map((_, i) => {
    const seg = document.createElement("div");
    seg.className = "story-seg";
    const fill = document.createElement("div");
    fill.className = "story-seg-fill";
    seg.appendChild(fill);
    progressHost.appendChild(seg);
    return fill;
  });

  const scriptItems = SCRIPT.map((item, i) => {
    const btn = document.createElement("button");
    btn.type = "button";
    btn.className = "script-item";
    btn.innerHTML = `<div class="meta"><span>${item.title}</span><span>${item.time}</span></div><p>${item.text}</p>`;
    btn.addEventListener("click", () => goTo(i, true));
    scriptList.appendChild(btn);
    return btn;
  });

  function formatSec(ms) {
    const s = Math.floor(ms / 1000);
    return `00:${String(Math.min(s, 59)).padStart(2, "0")}`;
  }

  function playChime() {
    if (!soundOn) return;
    try {
      audioCtx = audioCtx || new (window.AudioContext || window.webkitAudioContext)();
      if (audioCtx.state === "suspended") audioCtx.resume();
      const now = audioCtx.currentTime;
      const osc = audioCtx.createOscillator();
      const gain = audioCtx.createGain();
      osc.type = "sine";
      osc.frequency.setValueAtTime(528 + current * 36, now);
      osc.frequency.exponentialRampToValueAtTime(792 + current * 24, now + 0.18);
      gain.gain.setValueAtTime(0.001, now);
      gain.gain.exponentialRampToValueAtTime(0.08, now + 0.03);
      gain.gain.exponentialRampToValueAtTime(0.0001, now + 0.45);
      osc.connect(gain).connect(audioCtx.destination);
      osc.start(now);
      osc.stop(now + 0.48);
    } catch (_) {}
  }

  function renderUI() {
    scenes.forEach((s, i) => s.classList.toggle("active", i === current));
    scriptItems.forEach((el, i) => el.classList.toggle("active", i === current));
    fills.forEach((fill, i) => {
      if (i < current) fill.style.width = "100%";
      else if (i > current) fill.style.width = "0%";
      else fill.style.width = `${Math.min(100, (elapsedInScene / durations[i]) * 100)}%`;
    });
    const prevMs = durations.slice(0, current).reduce((a, b) => a + b, 0);
    timerEl.textContent = `${formatSec(prevMs + elapsedInScene)} / ${formatSec(totalMs)}`;
    btnPlay.textContent = playing ? "إيقاف مؤقت" : "تشغيل";
  }

  function goTo(index, userTriggered = false) {
    current = (index + scenes.length) % scenes.length;
    elapsedInScene = 0;
    lastTick = performance.now();
    renderUI();
    if (userTriggered || playing) playChime();
  }

  function tick(now) {
    const dt = now - lastTick;
    lastTick = now;
    if (playing) {
      elapsedInScene += dt;
      if (elapsedInScene >= durations[current]) {
        goTo(current + 1);
      } else {
        renderUI();
      }
    }
    requestAnimationFrame(tick);
  }

  // Animated SHA-256 preview shimmer
  const hexChars = "0123456789abcdef";
  setInterval(() => {
    if (!hashPreview || !scenes[4].classList.contains("active")) return;
    let out = "";
    for (let i = 0; i < 64; i++) out += hexChars[Math.floor(Math.random() * 16)];
    hashPreview.textContent = out;
  }, 420);

  // Subtle emerald & champagne gold ambient sparks
  const canvas = document.getElementById("spark-canvas");
  const ctx = canvas.getContext("2d");
  const particles = Array.from({ length: 28 }, () => ({
    x: Math.random(),
    y: Math.random(),
    r: 0.8 + Math.random() * 2.1,
    vy: 0.00018 + Math.random() * 0.00038,
    gold: Math.random() > 0.45,
    a: 0.25 + Math.random() * 0.55,
  }));

  function resizeCanvas() {
    const rect = stage.getBoundingClientRect();
    canvas.width = Math.max(1, Math.round(rect.width));
    canvas.height = Math.max(1, Math.round(rect.height));
  }
  window.addEventListener("resize", resizeCanvas);
  resizeCanvas();

  function drawSparks() {
    ctx.clearRect(0, 0, canvas.width, canvas.height);
    for (const p of particles) {
      p.y -= p.vy;
      if (p.y < -0.04) {
        p.y = 1.04;
        p.x = Math.random();
      }
      ctx.beginPath();
      ctx.arc(p.x * canvas.width, p.y * canvas.height, p.r, 0, Math.PI * 2);
      ctx.fillStyle = p.gold
        ? `rgba(243, 213, 141, ${p.a})`
        : `rgba(44, 229, 179, ${p.a})`;
      ctx.fill();
    }
    requestAnimationFrame(drawSparks);
  }
  requestAnimationFrame(drawSparks);

  // Controls
  btnPlay.addEventListener("click", () => {
    playing = !playing;
    lastTick = performance.now();
    renderUI();
  });
  btnPrev.addEventListener("click", () => goTo(current - 1, true));
  btnNext.addEventListener("click", () => goTo(current + 1, true));
  btnRestart.addEventListener("click", () => {
    playing = true;
    goTo(0, true);
  });
  btnRatio.addEventListener("click", () => {
    const wide = stage.classList.toggle("ratio-16-9");
    stageLayout.classList.toggle("landscape", wide);
    btnRatio.textContent = wide ? "مقاس 9:16" : "مقاس 16:9";
    setTimeout(resizeCanvas, 60);
  });
  btnSound.addEventListener("click", () => {
    soundOn = !soundOn;
    btnSound.textContent = soundOn ? "مؤثرات صوتية: تشغيل" : "مؤثرات صوتية: إيقاف";
    btnSound.classList.toggle("active", soundOn);
    if (soundOn) playChime();
  });
  btnRecord.addEventListener("click", () => {
    document.body.classList.add("recording-mode");
    playing = true;
    goTo(0, true);
    setTimeout(resizeCanvas, 80);
  });
  btnExitRecord.addEventListener("click", () => {
    document.body.classList.remove("recording-mode");
    setTimeout(resizeCanvas, 80);
  });

  renderUI();
  requestAnimationFrame(tick);
})();
