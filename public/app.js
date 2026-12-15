const videoEl = document.getElementById('ktvVideo');
const stageOverlay = document.getElementById('stageOverlay');
const overlayContent = document.getElementById('overlayContent');
const playingBadge = document.getElementById('playingBadge');
const nowTitle = document.getElementById('nowTitle');
const nowArtist = document.getElementById('nowArtist');
const nextUpInfo = document.getElementById('nextUpInfo');
const marqueeText = document.getElementById('marqueeText');
const cacheStatusText = document.getElementById('cacheStatusText');

const btnPlayPause = document.getElementById('btnPlayPause');
const btnReplay = document.getElementById('btnReplay');
const btnNext = document.getElementById('btnNext');
const btnFullscreen = document.getElementById('btnFullscreen');
const btnPreTranscode = document.getElementById('btnPreTranscode');
const btnModeToggle = document.getElementById('btnModeToggle');
const btnClearQueue = document.getElementById('btnClearQueue');
const volumeSlider = document.getElementById('volumeSlider');

const searchInput = document.getElementById('searchInput');
const categoryPills = document.getElementById('categoryPills');
const songListEl = document.getElementById('songList');
const queueListEl = document.getElementById('queueList');
const songCountEl = document.getElementById('songCount');
const queueCountEl = document.getElementById('queueCount');
const mainLayout = document.getElementById('mainLayout');
const toastContainer = document.getElementById('toastContainer');

let allSongs = [];
let categories = [];
let selectedCategory = 'ALL';
let searchQuery = '';
let remoteMode = false;
let currentUid = null;
let lastCommandSeq = 0;
let currentState = null;

// --- Web Audio API 聲道切換 (左伴唱 / 右原唱 / 立體聲) ---
let audioCtx = null;
let sourceNode = null;
let splitter = null;
let merger = null;
let gainLL, gainLR, gainRL, gainRR;
let audioInitialized = false;

function initWebAudio() {
  if (audioInitialized) {
    if (audioCtx && audioCtx.state === 'suspended') {
      audioCtx.resume().catch(() => {});
    }
    return;
  }
  try {
    const AudioContext = window.AudioContext || window.webkitAudioContext;
    audioCtx = new AudioContext();
    sourceNode = audioCtx.createMediaElementSource(videoEl);
    splitter = audioCtx.createChannelSplitter(2);
    merger = audioCtx.createChannelMerger(2);

    gainLL = audioCtx.createGain();
    gainLR = audioCtx.createGain();
    gainRL = audioCtx.createGain();
    gainRR = audioCtx.createGain();

    sourceNode.connect(splitter);

    // Left input -> L & R output
    splitter.connect(gainLL, 0);
    splitter.connect(gainLR, 0);
    gainLL.connect(merger, 0, 0);
    gainLR.connect(merger, 0, 1);

    // Right input -> L & R output
    splitter.connect(gainRL, 1);
    splitter.connect(gainRR, 1);
    gainRL.connect(merger, 0, 0);
    gainRR.connect(merger, 0, 1);

    merger.connect(audioCtx.destination);
    audioInitialized = true;
    applyAudioMode(currentState?.audioMode || 'left');
  } catch (err) {
    console.warn('Web Audio API 初始化失敗，將使用預設播放:', err);
  }
}

function applyAudioMode(mode) {
  document.querySelectorAll('.btn-chip[data-audio]').forEach((btn) => {
    btn.classList.toggle('active', btn.dataset.audio === mode);
  });
  if (!audioInitialized) return;

  if (mode === 'left') {
    gainLL.gain.value = 1;
    gainLR.gain.value = 1;
    gainRL.gain.value = 0;
    gainRR.gain.value = 0;
  } else if (mode === 'right') {
    gainLL.gain.value = 0;
    gainLR.gain.value = 0;
    gainRL.gain.value = 1;
    gainRR.gain.value = 1;
  } else {
    gainLL.gain.value = 1;
    gainLR.gain.value = 0;
    gainRL.gain.value = 0;
    gainRR.gain.value = 1;
  }
}

// --- Toast ---
function showToast(msg) {
  const el = document.createElement('div');
  el.className = 'toast';
  el.textContent = msg;
  toastContainer.appendChild(el);
  setTimeout(() => el.remove(), 2600);
}

// --- API Helpers ---
async function apiPost(url, body = {}) {
  const res = await fetch(url, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  });
  if (!res.ok) {
    const err = await res.json().catch(() => ({}));
    throw new Error(err.error || '請求失敗');
  }
  return res.json();
}

async function loadSongs() {
  const res = await fetch('/api/songs');
  const data = await res.json();
  allSongs = data.songs || [];
  categories = data.categories || [];
  songCountEl.textContent = allSongs.length;
  renderCategories();
  renderSongs();
}

function renderCategories() {
  const counts = { ALL: allSongs.length };
  for (const s of allSongs) {
    counts[s.category] = (counts[s.category] || 0) + 1;
  }

  const pills = [
    { key: 'ALL', label: `全部 (${counts.ALL})` },
    ...categories.map((cat) => ({
      key: cat,
      label: `${cat.replace(/（.*?）/, '')} (${counts[cat] || 0})`,
    })),
  ];

  categoryPills.innerHTML = '';
  for (const p of pills) {
    const btn = document.createElement('button');
    btn.className = `cat-pill ${selectedCategory === p.key ? 'active' : ''}`;
    btn.textContent = p.label;
    btn.onclick = () => {
      selectedCategory = p.key;
      renderCategories();
      renderSongs();
    };
    categoryPills.appendChild(btn);
  }
}

function renderSongs() {
  const q = searchQuery.trim().toLowerCase();
  const filtered = allSongs.filter((s) => {
    if (selectedCategory !== 'ALL' && s.category !== selectedCategory) return false;
    if (!q) return true;
    return (
      s.title.toLowerCase().includes(q) ||
      s.artist.toLowerCase().includes(q) ||
      s.filename.toLowerCase().includes(q)
    );
  });

  if (filtered.length === 0) {
    songListEl.innerHTML = '<div class="empty-state">找不到符合條件的歌曲</div>';
    return;
  }

  const frag = document.createDocumentFragment();
  filtered.forEach((song, idx) => {
    const card = document.createElement('div');
    card.className = 'song-card';

    const statusTag = song.cached
      ? '<span class="tag tag-ready">⚡ 就緒</span>'
      : song.transcoding
        ? '<span class="tag tag-busy">⏳ 轉檔中</span>'
        : '<span class="tag">MPG</span>';

    const numLabel = song.rank ? String(song.rank).padStart(2, '0') : idx + 1;

    card.innerHTML = `
      <div class="song-meta">
        <div class="song-num">${numLabel}</div>
        <div class="song-text">
          <div class="song-title" title="${escapeHtml(song.title)}">${escapeHtml(song.title)}</div>
          <div class="song-sub">
            <span>${escapeHtml(song.artist)}</span>
            ${statusTag}
          </div>
        </div>
      </div>
      <div class="song-actions">
        <button class="btn btn-secondary btn-sm btn-insert">插播</button>
        <button class="btn btn-primary btn-sm btn-queue">點歌</button>
      </div>
    `;

    card.querySelector('.btn-insert').onclick = () => queueSong(song, 'next');
    card.querySelector('.btn-queue').onclick = () => queueSong(song, 'normal');
    frag.appendChild(card);
  });

  songListEl.innerHTML = '';
  songListEl.appendChild(frag);
}

async function queueSong(song, priority) {
  initWebAudio();
  try {
    await apiPost('/api/queue', { songId: song.id, priority });
    showToast(priority === 'next' ? `已插播：${song.title}` : `已點歌：${song.title}`);
  } catch (err) {
    showToast(`點歌失敗：${err.message}`);
  }
}

function renderQueue(state) {
  queueCountEl.textContent = state.queue.length;

  if (state.queue.length === 0) {
    queueListEl.innerHTML = '<div class="empty-state">目前沒有待播歌曲，快去點歌台選歌吧！</div>';
    return;
  }

  const frag = document.createDocumentFragment();
  state.queue.forEach((item, idx) => {
    const card = document.createElement('div');
    card.className = 'queue-card';
    const statusTag = item.cached
      ? '<span class="tag tag-ready">⚡ 就緒</span>'
      : item.transcoding
        ? '<span class="tag tag-busy">⏳ 轉檔中</span>'
        : '<span class="tag">等待轉檔</span>';

    card.innerHTML = `
      <div class="song-meta">
        <div class="song-num">${idx + 1}</div>
        <div class="song-text">
          <div class="song-title">${escapeHtml(item.title)}</div>
          <div class="song-sub">
            <span>${escapeHtml(item.artist)}</span>
            ${statusTag}
          </div>
        </div>
      </div>
      <div class="queue-actions">
        <button class="btn btn-accent btn-sm btn-top" title="移到下一首">插播</button>
        <button class="btn btn-ghost btn-sm btn-up" title="上移">↑</button>
        <button class="btn btn-danger-ghost btn-sm btn-del" title="刪除">✕</button>
      </div>
    `;

    card.querySelector('.btn-top').onclick = () => apiPost('/api/queue/reorder', { uid: item.uid, action: 'top' });
    card.querySelector('.btn-up').onclick = () => apiPost('/api/queue/reorder', { uid: item.uid, action: 'up' });
    card.querySelector('.btn-del').onclick = () => apiPost('/api/queue/reorder', { uid: item.uid, action: 'remove' });
    frag.appendChild(card);
  });

  queueListEl.innerHTML = '';
  queueListEl.appendChild(frag);
}

function setOverlay(mode, title = '', desc = '') {
  if (mode === 'hidden') {
    stageOverlay.classList.add('hidden');
    return;
  }
  stageOverlay.classList.remove('hidden');
  if (mode === 'loading') {
    overlayContent.innerHTML = `
      <div class="spinner"></div>
      <h2>${escapeHtml(title || '正在轉檔準備中...')}</h2>
      <p>${escapeHtml(desc || '首次播放需將 MPG 轉為串流格式，約需 3~6 秒')}</p>
    `;
  } else {
    overlayContent.innerHTML = `
      <div class="overlay-icon">🎶</div>
      <h2>尚未點播歌曲</h2>
      <p>請從右側歌庫選擇想唱的歌曲，系統將自動為您播放</p>
    `;
  }
}

function handleStateUpdate(state) {
  currentState = state;

  // Update cache stats
  const { cachedCount, totalCount, batchTranscoding } = state.cacheStats;
  cacheStatusText.textContent = `共 ${totalCount} 首歌曲 ｜ 已快取 ${cachedCount}/${totalCount}`;
  btnPreTranscode.disabled = batchTranscoding || cachedCount === totalCount;
  btnPreTranscode.textContent = batchTranscoding
    ? `⏳ 轉檔中 (${cachedCount}/${totalCount})`
    : cachedCount === totalCount
      ? '✅ 全部已就緒'
      : '⚡ 預先轉檔全部';

  // Sync song list cache badges lightly
  const statusMap = new Map();
  if (state.current) statusMap.set(state.current.songId, state.current);
  state.queue.forEach((q) => statusMap.set(q.songId, q));
  let songsChanged = false;
  for (const s of allSongs) {
    const ref = statusMap.get(s.id);
    if (ref && (s.cached !== ref.cached || s.transcoding !== ref.transcoding)) {
      s.cached = ref.cached;
      s.transcoding = ref.transcoding;
      songsChanged = true;
    }
  }
  if (songsChanged || cachedCount === totalCount) {
    loadSongsCachedRefresh(state);
  }

  // Now playing & next up
  if (state.current) {
    playingBadge.textContent = '播放中';
    playingBadge.classList.add('active');
    nowTitle.textContent = state.current.title;
    nowArtist.textContent = state.current.artist;
  } else {
    playingBadge.textContent = '待機中';
    playingBadge.classList.remove('active');
    nowTitle.textContent = '尚未播放';
    nowArtist.textContent = '請點選歌曲';
  }

  const nextSong = state.queue[0];
  nextUpInfo.textContent = nextSong ? `下一首：${nextSong.title}` : '下一首：無';
  marqueeText.textContent = state.current
    ? `🎵 目前播放：${state.current.title} (${state.current.artist})${nextSong ? `   ｜   ⏭ 下一首：${nextSong.title}` : ''}`
    : '歡迎光臨！請從右側歌庫點選歌曲開始歡唱';

  applyAudioMode(state.audioMode);
  renderQueue(state);

  // Playback control in TV mode
  if (!remoteMode) {
    if (!state.current) {
      if (currentUid !== null) {
        currentUid = null;
        videoEl.pause();
        videoEl.removeAttribute('src');
        videoEl.load();
      }
      setOverlay('idle');
    } else if (state.current.uid !== currentUid) {
      currentUid = state.current.uid;
      startPlayingSong(state.current);
    }

    if (state.lastCommand && state.lastCommand.seq > lastCommandSeq) {
      lastCommandSeq = state.lastCommand.seq;
      if (state.lastCommand.type === 'replay' && state.current) {
        videoEl.currentTime = 0;
        videoEl.play().catch(() => {});
      } else if (state.lastCommand.type === 'togglePlay' && state.current) {
        if (videoEl.paused) videoEl.play().catch(() => {});
        else videoEl.pause();
      }
    }
  }
}

let lastCachedCount = -1;
function loadSongsCachedRefresh(state) {
  if (state.cacheStats.cachedCount !== lastCachedCount) {
    lastCachedCount = state.cacheStats.cachedCount;
    fetch('/api/songs')
      .then((r) => r.json())
      .then((d) => {
        allSongs = d.songs || allSongs;
        renderSongs();
      })
      .catch(() => {});
  } else {
    renderSongs();
  }
}

function startPlayingSong(item) {
  setOverlay('loading', `正在準備：${item.title}`, item.cached ? '載入影片串流中...' : '首次播放轉檔中，約需 3~6 秒...');
  videoEl.src = `/api/video/${item.songId}?t=${Date.now()}`;
  videoEl.load();
  videoEl.play().catch(() => {
    // Autoplay might be blocked until user clicks play
    setOverlay('hidden');
  });
}

// --- Video Events ---
videoEl.addEventListener('canplay', () => {
  if (!remoteMode && currentState?.current) {
    setOverlay('hidden');
  }
});

videoEl.addEventListener('play', () => {
  initWebAudio();
  btnPlayPause.textContent = '⏸ 暫停';
});

videoEl.addEventListener('pause', () => {
  btnPlayPause.textContent = '▶ 播放';
});

videoEl.addEventListener('ended', () => {
  if (!remoteMode) {
    apiPost('/api/player/next').catch(() => {});
  }
});

// --- UI Events ---
btnPlayPause.onclick = () => {
  initWebAudio();
  if (remoteMode) {
    apiPost('/api/player/toggle');
  } else if (videoEl.src) {
    if (videoEl.paused) videoEl.play().catch(() => {});
    else videoEl.pause();
  }
};

btnReplay.onclick = () => {
  initWebAudio();
  apiPost('/api/player/replay');
};

btnNext.onclick = () => {
  initWebAudio();
  apiPost('/api/player/next');
};

document.querySelectorAll('.btn-chip[data-audio]').forEach((btn) => {
  btn.onclick = () => {
    initWebAudio();
    apiPost('/api/player/audio', { mode: btn.dataset.audio });
  };
});

volumeSlider.oninput = () => {
  videoEl.volume = Number(volumeSlider.value);
};

btnFullscreen.onclick = () => {
  const stage = document.getElementById('videoStage');
  if (document.fullscreenElement) {
    document.exitFullscreen();
  } else if (stage.requestFullscreen) {
    stage.requestFullscreen();
  }
};

btnPreTranscode.onclick = async () => {
  try {
    await apiPost('/api/transcode-all');
    showToast('已開始在背景預先轉檔全部歌曲');
  } catch (err) {
    showToast(err.message);
  }
};

btnModeToggle.onclick = () => {
  remoteMode = !remoteMode;
  mainLayout.classList.toggle('remote-mode', remoteMode);
  btnModeToggle.textContent = remoteMode ? '📺 播放模式' : '📱 遙控模式';
  if (remoteMode) {
    videoEl.pause();
    videoEl.removeAttribute('src');
    videoEl.load();
    currentUid = null;
    showToast('已切換為手機遙控模式（此裝置不播放影片）');
  } else if (currentState?.current) {
    currentUid = currentState.current.uid;
    startPlayingSong(currentState.current);
  }
};

btnClearQueue.onclick = () => apiPost('/api/queue/reorder', { action: 'clear' });

searchInput.addEventListener('input', (e) => {
  searchQuery = e.target.value;
  renderSongs();
});

document.querySelectorAll('.tab-btn').forEach((btn) => {
  btn.onclick = () => {
    const tab = btn.dataset.tab;
    document.querySelectorAll('.tab-btn').forEach((b) => b.classList.toggle('active', b === btn));
    document.getElementById('panelSongs').classList.toggle('active', tab === 'songs');
    document.getElementById('panelQueue').classList.toggle('active', tab === 'queue');
  };
});

function escapeHtml(str) {
  return String(str)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

// --- Boot ---
loadSongs();
const evtSource = new EventSource('/api/events');
evtSource.onmessage = (e) => {
  try {
    const state = JSON.parse(e.data);
    handleStateUpdate(state);
  } catch {}
};
