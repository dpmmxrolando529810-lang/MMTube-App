(() => {
  'use strict';

  const urlInput = document.getElementById('urlInput');
  const pasteBtn = document.getElementById('pasteBtn');
  const downloadBtn = document.getElementById('downloadBtn');
  const statusBox = document.getElementById('statusBox');
  const platformBadge = document.getElementById('platformBadge');
  const modeGrid = document.getElementById('modeGrid');
  const apiUrlInput = document.getElementById('apiUrlInput');
  const botUserInput = document.getElementById('botUserInput');
  const saveSettingsBtn = document.getElementById('saveSettingsBtn');
  const historyList = document.getElementById('historyList');
  const installBtn = document.getElementById('installBtn');

  let selectedMode = 'video_max';
  let deferredInstallPrompt = null;

  // Register Service Worker for Offline/Instant PWA Load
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
    const u = (raw || '').toLowerCase();
    if (u.includes('youtube.com') || u.includes('youtu.be')) return 'YouTube';
    if (u.includes('facebook.com') || u.includes('fb.watch') || u.includes('fb.com')) return 'Facebook';
    if (u.includes('tiktok.com') || u.includes('vt.tiktok.com')) return 'TikTok';
    return 'Ready';
  }

  function showStatus(msg, type = '') {
    statusBox.textContent = msg;
    statusBox.className = 'status-box show ' + type;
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
    platformBadge.textContent = detectPlatform(urlInput.value);
  });

  modeGrid.addEventListener('click', (e) => {
    const btn = e.target.closest('.mode-btn');
    if (!btn) return;
    modeGrid.querySelectorAll('.mode-btn').forEach((b) => b.classList.remove('active'));
    btn.classList.add('active');
    selectedMode = btn.dataset.mode;
  });

  urlInput.addEventListener('input', () => {
    platformBadge.textContent = detectPlatform(urlInput.value);
  });

  pasteBtn.addEventListener('click', async () => {
    try {
      const txt = await navigator.clipboard.readText();
      if (txt) {
        urlInput.value = txt.trim();
        platformBadge.textContent = detectPlatform(urlInput.value);
      }
    } catch {
      showStatus('Clipboard permission required — paste manually.', 'err');
    }
  });

  saveSettingsBtn.addEventListener('click', () => {
    localStorage.setItem('mmtube_api_url', apiUrlInput.value.trim());
    localStorage.setItem('mmtube_bot_user', botUserInput.value.trim().replace(/^@/, ''));
    showStatus('Settings saved locally.', 'ok');
  });

  downloadBtn.addEventListener('click', async () => {
    const url = urlInput.value.trim();
    if (!url.startsWith('http')) {
      showStatus('Please enter a valid YouTube, Facebook, or TikTok URL.', 'err');
      return;
    }
    const platform = detectPlatform(url);
    pushHistory(url, platform, selectedMode);

    const apiUrl = (localStorage.getItem('mmtube_api_url') || '').trim();
    const botUser = (localStorage.getItem('mmtube_bot_user') || '').trim();

    if (apiUrl) {
      showStatus(`Requesting ${platform} (${selectedMode}) from MMTube API...`);
      try {
        const res = await fetch(apiUrl, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ url, mode: selectedMode, platform })
        });
        const data = await res.json();
        if (data.download_url) {
          showStatus('Ready! Starting direct download...', 'ok');
          window.location.href = data.download_url;
          return;
        }
        showStatus(data.message || 'Task queued on MMTube Cloud Worker!', 'ok');
      } catch (err) {
        showStatus('API request failed: ' + err.message, 'err');
      }
      return;
    }

    if (botUser) {
      showStatus(`Opening Telegram @${botUser}...`, 'ok');
      window.open(`https://t.me/${encodeURIComponent(botUser)}`, '_blank', 'noopener');
      return;
    }

    showStatus('Backend Settings ထဲမှာ MMTube API URL (သို့) Telegram Bot Username ထည့်ပေးပါ။', 'err');
  });

  // Handle Share Target (?url=... or ?text=...)
  const params = new URLSearchParams(window.location.search);
  const shared = params.get('url') || params.get('text') || '';
  if (shared.startsWith('http')) {
    urlInput.value = shared;
    platformBadge.textContent = detectPlatform(shared);
  }

  loadSettings();
  loadHistory();
})();
