(() => {
  'use strict';

  const API_URL = 'https://thukhant-mmtube-api.hf.space/api/download';
  const HEALTH_URL = 'https://thukhant-mmtube-api.hf.space/health';
  const API_TIMEOUT_MS = 240000;

  const appShell = document.getElementById('appShell');
  const urlInput = document.getElementById('urlInput');
  const pasteBtn = document.getElementById('pasteBtn');
  const checkBtn = document.getElementById('checkBtn');
  const choiceBox = document.getElementById('choiceBox');
  const detectedTitle = document.getElementById('detectedTitle');
  const pickVideoBtn = document.getElementById('pickVideoBtn');
  const pickMusicBtn = document.getElementById('pickMusicBtn');
  const statusMsg = document.getElementById('statusMsg');
  const apiStatus = document.getElementById('apiStatus');
  const apiStatusText = document.getElementById('apiStatusText');
  const historySec = document.getElementById('historySec');
  const historyList = document.getElementById('historyList');

  let currentUrl = '';
  let currentPlatform = '';
  let busy = false;
  const deviceProfile = { codec: 'vp9', hdr: false, screen: `${screen.width}x${screen.height}` };

  if ('serviceWorker' in navigator) {
    window.addEventListener('load', () => {
      navigator.serviceWorker.register('./sw.js').catch(() => {});
    });
  }

  // Silent background API pre-warm
  fetch(HEALTH_URL, { mode: 'cors', cache: 'no-store' })
    .then((r) => {
      if (r.ok && apiStatus && apiStatusText) {
        apiStatus.classList.add('online');
        apiStatusText.textContent = 'Online';
      }
    })
    .catch(() => {});

  // Silent background Hardware Auto-Check (zero UI clutter)
  async function probeHardwareSilent() {
    try {
      const dpr = window.devicePixelRatio || 1;
      deviceProfile.screen = `${Math.round(screen.width * dpr)}x${Math.round(screen.height * dpr)}`;
      deviceProfile.hdr = window.matchMedia && window.matchMedia('(dynamic-range: high)').matches;
      if (!navigator.mediaCapabilities || !navigator.mediaCapabilities.decodingInfo) return;
      const test = async (ct) => {
        try {
          const info = await navigator.mediaCapabilities.decodingInfo({
            type: 'file',
            video: { contentType: ct, width: 3840, height: 2160, bitrate: 25000000, framerate: 60 }
          });
          return !!(info.supported && info.powerEfficient);
        } catch { return false; }
      };
      if (await test('video/mp4; codecs="av01.0.12M.08"')) deviceProfile.codec = 'av1';
      else if (await test('video/webm; codecs="vp09.00.51.08"')) deviceProfile.codec = 'vp9';
      else if (await test('video/mp4; codecs="hvc1.1.6.L150.90"')) deviceProfile.codec = 'hevc';
      else deviceProfile.codec = 'h264';
    } catch {}
  }
  if ('requestIdleCallback' in window) requestIdleCallback(probeHardwareSilent);
  else setTimeout(probeHardwareSilent, 150);

  function detectPlatform(raw) {
    const u = (raw || '').toLowerCase();
    if (u.includes('youtube.com') || u.includes('youtu.be')) return 'YouTube';
    if (u.includes('facebook.com') || u.includes('fb.watch') || u.includes('fb.com')) return 'Facebook';
    if (u.includes('tiktok.com') || u.includes('vt.tiktok.com')) return 'TikTok';
    return 'Web';
  }

  function showStatus(msg, isErr = false) {
    if (!statusMsg) return;
    statusMsg.textContent = msg;
    statusMsg.classList.remove('hidden', 'err');
    if (isErr) statusMsg.classList.add('err');
  }

  function setBusy(v) {
    busy = v;
    checkBtn.disabled = v;
    pickVideoBtn.disabled = v;
    pickMusicBtn.disabled = v;
  }

  function renderHistory() {
    let items = [];
    try { items = JSON.parse(localStorage.getItem('mmtube_history') || '[]'); } catch {}
    items = items.filter((it) => it && typeof it.url === 'string' && it.url.startsWith('http'));
    if (!items.length) {
      historySec.classList.add('hidden');
      appShell.classList.remove('has-history');
      return;
    }
    historySec.classList.remove('hidden');
    appShell.classList.add('has-history');
    const frag = document.createDocumentFragment();
    items.slice(0, 15).forEach((it) => {
      const div = document.createElement('div');
      div.className = 'history-item';
      const modeText = it.mode || 'Max';
      const platText = it.platform || detectPlatform(it.url);
      const timeText = it.time ? ` • ${it.time}` : '';
      div.innerHTML =
        `<div class="history-url"></div>` +
        `<div class="history-meta"></div>` +
        `<div class="history-status">100% Completed ✓</div>`;
      div.querySelector('.history-url').textContent = it.url;
      div.querySelector('.history-meta').textContent = `${platText} • ${modeText}${timeText}`;
      div.addEventListener('click', () => {
        urlInput.value = it.url;
        handleCheck(it.url);
      });
      frag.appendChild(div);
    });
    historyList.replaceChildren(frag);
  }

  function saveHistory(url, platform, modeLabel) {
    let items = [];
    try { items = JSON.parse(localStorage.getItem('mmtube_history') || '[]'); } catch {}
    items = items.filter((it) => it && typeof it.url === 'string' && it.url.startsWith('http'));
    items.unshift({
      url,
      platform,
      mode: modeLabel,
      time: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })
    });
    try { localStorage.setItem('mmtube_history', JSON.stringify(items.slice(0, 20))); } catch {}
    renderHistory();
  }

  function handleCheck(overrideUrl) {
    const raw = (overrideUrl !== undefined ? overrideUrl : urlInput.value).trim();
    if (!raw.startsWith('http://') && !raw.startsWith('https://')) {
      choiceBox.classList.add('hidden');
      showStatus('YouTube, Facebook သို့မဟုတ် TikTok Link အမှန်ထည့်ပေးပါ။', true);
      return;
    }
    currentUrl = raw;
    currentPlatform = detectPlatform(raw);
    detectedTitle.textContent = `${currentPlatform} • Max Quality Ready`;
    choiceBox.classList.remove('hidden');
    showStatus(`${currentPlatform} Link တွေ့ရှိပါပြီ — Video သို့မဟုတ် Music ရွေးပါ။`);
  }

  async function startDownload(mode, modeLabel) {
    if (busy) return;
    if (!currentUrl) {
      handleCheck();
      if (!currentUrl) return;
    }
    setBusy(true);
    let sec = 0;
    const baseMsg = `${currentPlatform} (${modeLabel}) 100% Max Quality ပြင်ဆင်နေပါသည်`;
    showStatus(`${baseMsg}...`);
    const ticker = setInterval(() => {
      sec += 1;
      showStatus(`${baseMsg}... (${sec}s)`);
    }, 1000);

    const controller = new AbortController();
    const timer = setTimeout(() => controller.abort(), API_TIMEOUT_MS);

    try {
      const res = await fetch(API_URL, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        signal: controller.signal,
        body: JSON.stringify({
          url: currentUrl,
          mode,
          platform: currentPlatform,
          codec: deviceProfile.codec,
          hdr: deviceProfile.hdr,
          screen: deviceProfile.screen
        })
      });
      const data = await res.json().catch(() => ({}));
      if (res.ok && data.download_url) {
        const sizeTag = data.size_mb ? ` (${data.size_mb} MB)` : '';
        showStatus(`ဒေါင်းလုဒ်စတင်ပါပြီ${sizeTag} ✓`);
        saveHistory(currentUrl, currentPlatform, modeLabel);
        const a = document.createElement('a');
        a.href = data.download_url;
        if (data.filename) a.download = data.filename;
        a.rel = 'noopener';
        document.body.appendChild(a);
        a.click();
        a.remove();
      } else {
        showStatus(`Error: ${data.message || 'HTTP ' + res.status}`, true);
      }
    } catch (e) {
      const msg = e && e.name === 'AbortError'
        ? 'အချိန်ကြာလွန်း၍ ပြန်စမ်းကြည့်ပေးပါ (Timeout)'
        : (e.message || 'API ချိတ်ဆက်မရပါ');
      showStatus(`Error: ${msg}`, true);
    } finally {
      clearInterval(ticker);
      clearTimeout(timer);
      setBusy(false);
    }
  }

  pasteBtn.addEventListener('click', async () => {
    try {
      const txt = (await navigator.clipboard.readText()).trim();
      if (txt) {
        urlInput.value = txt;
        handleCheck(txt);
      }
    } catch {
      urlInput.focus();
      showStatus('Input box ထဲတွင် ဖိထားပြီး Paste လုပ်ပေးပါ။');
    }
  });

  urlInput.addEventListener('keydown', (e) => {
    if (e.key === 'Enter') {
      e.preventDefault();
      handleCheck();
    }
  });

  checkBtn.addEventListener('click', () => handleCheck());
  pickVideoBtn.addEventListener('click', () => startDownload('video_max', 'Video'));
  pickMusicBtn.addEventListener('click', () => startDownload('audio_max', 'Music'));

  renderHistory();
})();
