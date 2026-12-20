(() => {
  'use strict';

  const DEFAULT_API_URL = 'https://thukhant-mmtube-api.hf.space/api/download';
  const HEALTH_URL = 'https://thukhant-mmtube-api.hf.space/health';

  const urlInput = document.getElementById('urlInput');
  const pasteBtn = document.getElementById('pasteBtn');
  const checkBtn = document.getElementById('checkBtn');
  const choiceBox = document.getElementById('choiceBox');
  const detectedTitle = document.getElementById('detectedTitle');
  const activeCodecBadge = document.getElementById('activeCodecBadge');
  const pickVideoBtn = document.getElementById('pickVideoBtn');
  const pickMusicBtn = document.getElementById('pickMusicBtn');
  const statusBox = document.getElementById('statusBox');
  const platformBadge = document.getElementById('platformBadge');
  const apiDot = document.getElementById('apiDot');
  const apiUrlInput = document.getElementById('apiUrlInput');
  const botUserInput = document.getElementById('botUserInput');
  const saveSettingsBtn = document.getElementById('saveSettingsBtn');
  const historyList = document.getElementById('historyList');
  const installBtn = document.getElementById('installBtn');

  const hwAv1El = document.getElementById('hwAv1');
  const hwVp9El = document.getElementById('hwVp9');
  const hwHevcEl = document.getElementById('hwHevc');
  const hwHdrEl = document.getElementById('hwHdr');
  const hwScreenEl = document.getElementById('hwScreen');
  const hwCodecEl = document.getElementById('hwCodec');
  const saveProfileBtn = document.getElementById('saveProfileBtn');

  let currentUrl = '';
  let currentPlatform = '';
  let deferredInstallPrompt = null;
  let deviceProfile = {
    av1: false,
    vp9: false,
    hevc: false,
    hdr: false,
    screen: '1080x1920',
    codec: 'H264'
  };

  if ('serviceWorker' in navigator) {
    window.addEventListener('load', () => {
      navigator.serviceWorker.register('./sw.js').catch(() => {});
    });
  }

  // Pre-warm HF Space TLS/HTTP2 connection immediately on page open
  fetch(HEALTH_URL, { mode: 'cors', cache: 'no-store' })
    .then(r => { if (r.ok && apiDot) apiDot.classList.add('online'); })
    .catch(() => {});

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

  function showStatus(msg) {
    statusBox.textContent = msg;
    statusBox.classList.add('show');
  }

  async function probeCodec(contentType) {
    if (!navigator.mediaCapabilities || !navigator.mediaCapabilities.decodingInfo) {
      return false;
    }
    try {
      const res = await navigator.mediaCapabilities.decodingInfo({
        type: 'file',
        video: {
          contentType,
          width: 3840,
          height: 2160,
          bitrate: 15000000,
          framerate: 60
        }
      });
      return Boolean(res.supported && res.powerEfficient);
    } catch {
      return false;
    }
  }

  function renderHardwareUI(profile) {
    hwAv1El.textContent = profile.av1 ? 'Hardware ✅' : 'Software ⚠️';
    hwAv1El.className = profile.av1 ? 'hw-ok' : 'hw-warn';

    hwVp9El.textContent = profile.vp9 ? 'Hardware ✅' : 'Software ⚠️';
    hwVp9El.className = profile.vp9 ? 'hw-ok' : 'hw-warn';

    hwHevcEl.textContent = profile.hevc ? 'Hardware ✅' : 'Software ⚠️';
    hwHevcEl.className = profile.hevc ? 'hw-ok' : 'hw-warn';

    hwHdrEl.textContent = profile.hdr ? 'HDR ✅' : 'SDR';
    hwHdrEl.className = profile.hdr ? 'hw-ok' : 'hw-muted';

    hwScreenEl.textContent = profile.screen;
    hwCodecEl.textContent = profile.codec;
    activeCodecBadge.textContent = `Auto Codec: ${profile.codec} (${profile.hdr ? 'HDR' : 'SDR'})`;
  }

  async function runHardwareAutoCheck() {
    const [av1, vp9, hevc] = await Promise.all([
      probeCodec('video/mp4; codecs="av01.0.12M.08"'),
      probeCodec('video/webm; codecs="vp09.00.51.08"'),
      probeCodec('video/mp4; codecs="hvc1.1.6.L153.B0"')
    ]);

    const hdr = Boolean(window.matchMedia && window.matchMedia('(dynamic-range: high)').matches);
    const dpr = window.devicePixelRatio || 1;
    const screenRes = `${Math.round(window.screen.width * dpr)}x${Math.round(window.screen.height * dpr)}`;

    let autoCodec = 'H264';
    if (av1) autoCodec = 'AV1';
    else if (vp9) autoCodec = 'VP9';
    else if (hevc) autoCodec = 'HEVC';

    deviceProfile = { av1, vp9, hevc, hdr, screen: screenRes, codec: autoCodec };
    localStorage.setItem('mmtube_device_profile', JSON.stringify(deviceProfile));
    renderHardwareUI(deviceProfile);
  }

  saveProfileBtn.addEventListener('click', () => {
    localStorage.setItem('mmtube_device_profile', JSON.stringify(deviceProfile));
    showStatus(`✅ Device Profile သိမ်းပြီးပါပြီ (Auto Codec: ${deviceProfile.codec} • ${deviceProfile.hdr ? 'HDR' : 'SDR'})`);
  });

  function detectPlatform(raw) {
    const u = (raw || '').trim().toLowerCase();
    if (!u.startsWith('http://') && !u.startsWith('https://')) return null;
    if (u.includes('youtube.com') || u.includes('youtu.be')) return 'YouTube';
    if (u.includes('facebook.com') || u.includes('fb.watch') || u.includes('fb.com')) return 'Facebook';
    if (u.includes('tiktok.com')) return 'TikTok (No WM)';
    return null;
  }

  function loadSettings() {
    const savedApi = localStorage.getItem('mmtube_api_url');
    apiUrlInput.value = savedApi || DEFAULT_API_URL;
    botUserInput.value = localStorage.getItem('mmtube_bot_user') || '';

    try {
      const savedProfile = JSON.parse(localStorage.getItem('mmtube_device_profile') || 'null');
      if (savedProfile && savedProfile.codec) {
        deviceProfile = savedProfile;
        renderHardwareUI(deviceProfile);
      }
    } catch {}
    renderHistory();
  }

  function addHistory(url, platform, modeLabel) {
    const items = JSON.parse(localStorage.getItem('mmtube_history') || '[]');
    items.unshift({ url, platform, modeLabel, time: new Date().toLocaleTimeString() });
    localStorage.setItem('mmtube_history', JSON.stringify(items.slice(0, 10)));
    renderHistory();
  }

  function renderHistory() {
    const items = JSON.parse(localStorage.getItem('mmtube_history') || '[]');
    if (!items.length) {
      historyList.innerHTML = '<small style="color:var(--muted);">No downloads yet.</small>';
      return;
    }
    historyList.innerHTML = items.map(item => `
      <div class="history-item">
        <strong>${item.platform} • ${item.modeLabel} (${item.time})</strong>
        <a href="${item.url}" target="_blank" rel="noopener">${item.url}</a>
      </div>
    `).join('');
  }

  pasteBtn.addEventListener('click', async () => {
    try {
      const text = await navigator.clipboard.readText();
      if (text) {
        urlInput.value = text.trim();
        checkLink();
      }
    } catch {
      showStatus('Clipboard ခွင့်ပြုချက်မရပါ — Link ကို ကိုယ်တိုင် Paste လုပ်ပေးပါ။');
    }
  });

  urlInput.addEventListener('keydown', (e) => {
    if (e.key === 'Enter') checkLink();
  });

  function checkLink() {
    const url = urlInput.value.trim();
    const platform = detectPlatform(url);
    if (!platform) {
      choiceBox.classList.add('hidden');
      platformBadge.textContent = 'Invalid';
      showStatus('⚠️ YouTube, Facebook သို့မဟုတ် TikTok Link အမှန်ထည့်ပေးပါ။');
      return;
    }
    currentUrl = url;
    currentPlatform = platform;
    platformBadge.textContent = platform;
    detectedTitle.textContent = `✅ ${platform} Link တွေ့ရှိပါပြီ — ရွေးချယ်ပါ`;
    choiceBox.classList.remove('hidden');
    showStatus(`${platform} Link စစ်ဆေးပြီးပါပြီ။ Auto Codec (${deviceProfile.codec}) ဖြင့် Video သို့မဟုတ် Music ရွေးပါ။`);
  }

  checkBtn.addEventListener('click', checkLink);

  async function startDownload(mode, modeLabel) {
    if (!currentUrl) {
      showStatus('⚠️ ဦးစွာ Link ထည့်ပြီး Check Link နှိပ်ပါ။');
      return;
    }

    const apiUrl = (apiUrlInput.value.trim() || DEFAULT_API_URL);
    const botUser = botUserInput.value.trim().replace(/^@/, '');

    pickVideoBtn.disabled = true;
    pickMusicBtn.disabled = true;
    showStatus(`⚡ ${currentPlatform} (${modeLabel} • ${deviceProfile.codec}) 100% Max Quality ပြင်ဆင်နေပါသည်...`);

    try {
      const resp = await fetch(apiUrl, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({
          url: currentUrl,
          mode,
          platform: currentPlatform,
          codec: deviceProfile.codec.toLowerCase(),
          hdr: deviceProfile.hdr,
          screen: deviceProfile.screen
        })
      });
      const data = await resp.json();
      if (resp.ok && data.download_url) {
        addHistory(currentUrl, currentPlatform, `${modeLabel} [${data.codec || deviceProfile.codec}]`);
        showStatus(`✅ အဆင်သင့်ဖြစ်ပါပြီ (${data.size_mb ? data.size_mb + ' MB' : 'Direct Max'}) — ဒေါင်းလုဒ်စတင်နေပါသည်...`);
        window.location.href = data.download_url;
      } else {
        showStatus(`⚠️ Server Error: ${data.message || 'Download မအောင်မြင်ပါ'}`);
      }
    } catch (err) {
      if (botUser) {
        window.open(`https://t.me/${botUser}`, '_blank');
      }
      showStatus(`⚠️ API ချိတ်ဆက်မရပါ: ${err.message}`);
    } finally {
      pickVideoBtn.disabled = false;
      pickMusicBtn.disabled = false;
    }
  }

  pickVideoBtn.addEventListener('click', () => startDownload('video_max', '🎬 Video'));
  pickMusicBtn.addEventListener('click', () => startDownload('audio_max', '🎵 Music'));

  saveSettingsBtn.addEventListener('click', () => {
    localStorage.setItem('mmtube_api_url', apiUrlInput.value.trim() || DEFAULT_API_URL);
    localStorage.setItem('mmtube_bot_user', botUserInput.value.trim());
    showStatus('✅ Backend Settings သိမ်းပြီးပါပြီ။');
  });

  loadSettings();
  runHardwareAutoCheck();
})();
