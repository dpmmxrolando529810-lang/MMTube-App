(() => {
  'use strict';

  const urlInput = document.getElementById('urlInput');
  const pasteBtn = document.getElementById('pasteBtn');
  const checkBtn = document.getElementById('checkBtn');
  const choiceBox = document.getElementById('choiceBox');
  const detectedTitle = document.getElementById('detectedTitle');
  const pickVideoBtn = document.getElementById('pickVideoBtn');
  const pickMusicBtn = document.getElementById('pickMusicBtn');
  const statusBox = document.getElementById('statusBox');
  const platformBadge = document.getElementById('platformBadge');
  const apiUrlInput = document.getElementById('apiUrlInput');
  const botUserInput = document.getElementById('botUserInput');
  const saveSettingsBtn = document.getElementById('saveSettingsBtn');
  const historyList = document.getElementById('historyList');
  const installBtn = document.getElementById('installBtn');

  let currentUrl = '';
  let currentPlatform = '';
  let deferredInstallPrompt = null;

  if ('serviceWorker' in navigator) {
    window.addEventListener('load', () => {
      navigator.serviceWorker.register('./sw.js').catch(() => {});
    });
  }

  window.addEventListener('beforeinstallprompt', (e) => {
    e.preventDefault();
    deferredInstallPrompt = e;
    installBtn.classList.remove('hidden');
  });

  installBtn.addEventListener('click', async () => {
    if (!deferredInstallPrompt) return;
    deferredInstallPrompt.prompt();
    await deferredInstallPrompt.userChoice;
    deferredInstallPrompt = null;
    installBtn.classList.add('hidden');
  });

  function detectPlatform(raw) {
    const u = (raw || '').trim().toLowerCase();
    if (!u.startsWith('http://') && !u.startsWith('https://')) return null;
    if (u.includes('youtube.com') || u.includes('youtu.be')) return 'YouTube';
    if (u.includes('facebook.com') || u.includes('fb.watch') || u.includes('fb.com')) return 'Facebook';
    if (u.includes('tiktok.com') || u.includes('vt.tiktok.com')) return 'TikTok (No WM)';
    return null;
  }

  function showStatus(msg, type = '') {
    statusBox.textContent = msg;
    statusBox.className = 'status-box show ' + type;
  }

  function inspectLink() {
    const raw = urlInput.value.trim();
    const platform = detectPlatform(raw);
    if (!platform) {
      choiceBox.classList.add('hidden');
      platformBadge.textContent = 'Invalid';
      showStatus('YouTube, Facebook, သို့မဟုတ် TikTok Link အမှန်ထည့်ပေးပါ။', 'err');
      return;
    }
    currentUrl = raw;
    currentPlatform = platform;
    platformBadge.textContent = platform;
    detectedTitle.textContent = `✅ ${platform} Link တွေ့ရှိပါပြီ — ရွေးချယ်ပါ`;
    choiceBox.classList.remove('hidden');
    showStatus(`${platform} Link မှန်ကန်ပါတယ်။ Video သို့မဟုတ် Music ကို နှိပ်ရွေးပါ။`, 'ok');
  }

  async function triggerDownload(choice) {
    if (!currentUrl || !currentPlatform) return;
    const mode = choice === 'video' ? 'video_max' : 'audio_max';
    const label = choice === 'video' ? '🎬 Video (Max)' : '🎵 Music (Max)';
    pushHistory(currentUrl, currentPlatform, label);

    const apiUrl = (localStorage.getItem('mmtube_api_url') || '').trim();
    const botUser = (localStorage.getItem('mmtube_bot_user') || '').trim();

    if (apiUrl) {
      showStatus(`${currentPlatform} ${label} ကို MMTube API မှ ဆွဲယူနေပါတယ်...`);
      try {
        const res = await fetch(apiUrl, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ url: currentUrl, mode, platform: currentPlatform })
        });
        const data = await res.json();
        if (data.download_url) {
          showStatus('အဆင်သင့်ဖြစ်ပါပြီ — Download စတင်နေပါတယ်!', 'ok');
          window.location.href = data.download_url;
          return;
        }
        showStatus(data.message || 'MMTube Cloud Worker ဆီ ပို့ပြီးပါပြီ!', 'ok');
      } catch (err) {
        showStatus('API ချိတ်ဆက်မှု မအောင်မြင်ပါ: ' + err.message, 'err');
      }
      return;
    }

    if (botUser) {
      showStatus(`Telegram @${botUser} ဆီ ဖွင့်ပေးနေပါတယ်...`, 'ok');
      window.open(`https://t.me/${encodeURIComponent(botUser)}`, '_blank', 'noopener');
      return;
    }

    showStatus('Backend Settings ထဲမှာ Worker API URL (သို့) Telegram Bot Username ထည့်ပေးပါ။', 'err');
  }

  function loadSettings() {
    apiUrlInput.value = localStorage.getItem('mmtube_api_url') || '';
    botUserInput.value = localStorage.getItem('mmtube_bot_user') || '';
  }

  function loadHistory() {
    const items = JSON.parse(localStorage.getItem('mmtube_history') || '[]');
    if (!items.length) {
      historyList.innerHTML = '<small style="color:var(--muted);">No downloads yet.</small>';
      return;
    }
    historyList.innerHTML = items.map((item) => `
      <div class="history-item">
        <div class="history-meta">
          <div>${item.url.replace(/</g, '&lt;')}</div>
          <small>${item.platform} • ${item.mode} • ${item.time}</small>
        </div>
        <button class="btn btn-secondary" data-reuse="${encodeURIComponent(item.url)}" type="button">Use</button>
      </div>
    `).join('');
  }

  function pushHistory(url, platform, mode) {
    const items = JSON.parse(localStorage.getItem('mmtube_history') || '[]');
    items.unshift({
      url,
      platform,
      mode,
      time: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' })
    });
    localStorage.setItem('mmtube_history', JSON.stringify(items.slice(0, 20)));
    loadHistory();
  }

  historyList.addEventListener('click', (e) => {
    const btn = e.target.closest('[data-reuse]');
    if (!btn) return;
    urlInput.value = decodeURIComponent(btn.dataset.reuse);
    inspectLink();
  });

  checkBtn.addEventListener('click', inspectLink);
  pickVideoBtn.addEventListener('click', () => triggerDownload('video'));
  pickMusicBtn.addEventListener('click', () => triggerDownload('music'));

  pasteBtn.addEventListener('click', async () => {
    try {
      const txt = await navigator.clipboard.readText();
      if (txt) {
        urlInput.value = txt.trim();
        inspectLink();
      }
    } catch {
      showStatus('Clipboard ခွင့်ပြုချက်မရပါ — Link ကို ကိုယ်တိုင် Paste ထည့်ပေးပါ။', 'err');
    }
  });

  saveSettingsBtn.addEventListener('click', () => {
    localStorage.setItem('mmtube_api_url', apiUrlInput.value.trim());
    localStorage.setItem('mmtube_bot_user', botUserInput.value.trim().replace(/^@/, ''));
    showStatus('Settings သိမ်းပြီးပါပြီ။', 'ok');
  });

  const params = new URLSearchParams(window.location.search);
  const shared = params.get('url') || params.get('text') || '';
  if (shared.startsWith('http')) {
    urlInput.value = shared;
    inspectLink();
  }

  loadSettings();
  loadHistory();
})();
