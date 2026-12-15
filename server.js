const http = require('http');
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const os = require('os');
const { spawn } = require('child_process');

const PORT = Number(process.env.PORT) || 3000;
const ROOT_DIR = __dirname;
const CACHE_DIR = path.join(ROOT_DIR, 'cache');
const PUBLIC_DIR = path.join(ROOT_DIR, 'public');

if (!fs.existsSync(CACHE_DIR)) {
  fs.mkdirSync(CACHE_DIR, { recursive: true });
}

// --- Song Library Scanner & Metadata Parser ---

function parseSongMetadata(relPath) {
  const parts = relPath.split(path.sep);
  const category = parts.length > 1 ? parts[0] : '未分類';
  const filename = path.basename(relPath);
  const baseName = filename.replace(/\.mpg$/i, '').trim();

  let title = baseName;
  let artist = '';
  let rank = null;

  // Pattern 1: TOP20 e.g. "01  我不想忘記你  郭靜CLAIRE" or "15 西界  林俊傑"
  const topMatch = baseName.match(/^(\d{1,2})\s+(.+?)\s{2,}(.+)$/);
  if (topMatch) {
    rank = Number(topMatch[1]);
    title = topMatch[2].trim();
    artist = topMatch[3].trim();
  } else if (/[-_~]/.test(baseName)) {
    // Pattern 2: "施文彬&陳亞蘭_今夜我陪你_揚聲" or "SHE-老婆" or "江蕙+阿杜 -思念喲"
    const cleaned = baseName.replace(/_揚聲$/i, '').trim();
    const sepMatch = cleaned.match(/^(.+?)\s*[-_~]\s*(.+)$/);
    if (sepMatch) {
      artist = sepMatch[1].replace(/\s{2,}/g, '、').trim();
      title = sepMatch[2].trim();
    }
  } else {
    // Pattern 3: "袁小迪 曾心梅 - 今夜台北城" already handled above,
    // remaining are pure titles like "傷心酒店"
    title = baseName;
  }

  const id = crypto.createHash('sha1').update(relPath).digest('hex').slice(0, 10);
  return {
    id,
    title,
    artist: artist || '群星 / KTV伴唱',
    category,
    rank,
    filename,
    relPath,
    fullPath: path.join(ROOT_DIR, relPath),
  };
}

function scanSongs(dir, baseDir = dir) {
  const results = [];
  const entries = fs.readdirSync(dir, { withFileTypes: true });
  for (const entry of entries) {
    if (entry.name.startsWith('.') || entry.name === 'cache' || entry.name === 'public' || entry.name === 'node_modules') {
      continue;
    }
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      results.push(...scanSongs(full, baseDir));
    } else if (/\.mpg$/i.test(entry.name)) {
      const rel = path.relative(baseDir, full);
      results.push(parseSongMetadata(rel));
    }
  }
  return results;
}

const songs = scanSongs(ROOT_DIR).sort((a, b) => {
  if (a.category !== b.category) return a.category.localeCompare(b.category, 'zh-Hant');
  if (a.rank !== null && b.rank !== null) return a.rank - b.rank;
  return a.title.localeCompare(b.title, 'zh-Hant');
});
const songMap = new Map(songs.map((s) => [s.id, s]));

// --- FFmpeg Transcoding & Cache Manager ---

const activeTranscodes = new Map(); // songId -> Promise<string>

function getCachePath(songId) {
  return path.join(CACHE_DIR, `${songId}.mp4`);
}

function isCached(songId) {
  const p = getCachePath(songId);
  return fs.existsSync(p) && fs.statSync(p).size > 0;
}

function transcodeSong(songId) {
  if (isCached(songId)) {
    return Promise.resolve(getCachePath(songId));
  }
  if (activeTranscodes.has(songId)) {
    return activeTranscodes.get(songId);
  }

  const song = songMap.get(songId);
  if (!song) {
    return Promise.reject(new Error('Song not found'));
  }

  const outPath = getCachePath(songId);
  const tmpPath = `${outPath}.tmp.mp4`;

  const promise = new Promise((resolve, reject) => {
    const args = [
      '-y',
      '-i', song.fullPath,
      '-c:v', 'libx264',
      '-preset', 'ultrafast',
      '-crf', '20',
      '-pix_fmt', 'yuv420p',
      '-c:a', 'aac',
      '-b:a', '192k',
      '-movflags', '+faststart',
      tmpPath,
    ];

    const ff = spawn('ffmpeg', args, { windowsHide: true });
    let stderr = '';
    ff.stderr.on('data', (chunk) => {
      stderr += chunk.toString();
      if (stderr.length > 4000) stderr = stderr.slice(-2000);
    });

    ff.on('error', (err) => {
      activeTranscodes.delete(songId);
      broadcastState();
      reject(err);
    });

    ff.on('close', (code) => {
      activeTranscodes.delete(songId);
      if (code === 0 && fs.existsSync(tmpPath)) {
        fs.renameSync(tmpPath, outPath);
        broadcastState();
        resolve(outPath);
      } else {
        if (fs.existsSync(tmpPath)) fs.unlinkSync(tmpPath);
        broadcastState();
        reject(new Error(`ffmpeg exited with code ${code}: ${stderr.slice(-400)}`));
      }
    });
  });

  activeTranscodes.set(songId, promise);
  broadcastState();
  return promise;
}

let batchTranscoding = false;
async function preTranscodeAll() {
  if (batchTranscoding) return;
  batchTranscoding = true;
  broadcastState();
  try {
    const pending = songs.filter((s) => !isCached(s.id));
    const concurrency = 2;
    let idx = 0;
    async function worker() {
      while (idx < pending.length) {
        const song = pending[idx++];
        try {
          await transcodeSong(song.id);
        } catch (err) {
          console.error(`Failed to transcode ${song.filename}:`, err.message);
        }
      }
    }
    await Promise.all(Array.from({ length: concurrency }, worker));
  } finally {
    batchTranscoding = false;
    broadcastState();
  }
}

// --- KTV Shared State & SSE ---

const state = {
  current: null, // { uid, songId, startedAt }
  queue: [],     // [{ uid, songId, addedAt }]
  audioMode: 'left', // 'left' | 'right' | 'stereo'
  commandSeq: 0,
  lastCommand: null, // { seq, type: 'replay' | 'togglePlay' }
};

const sseClients = new Set();

function getPublicSongs() {
  return songs.map((s) => ({
    id: s.id,
    title: s.title,
    artist: s.artist,
    category: s.category,
    rank: s.rank,
    filename: s.filename,
    cached: isCached(s.id),
    transcoding: activeTranscodes.has(s.id),
  }));
}

function getPublicState() {
  const enrichItem = (item) => {
    const song = songMap.get(item.songId);
    return {
      uid: item.uid,
      songId: item.songId,
      addedAt: item.addedAt,
      startedAt: item.startedAt || null,
      title: song ? song.title : '未知歌曲',
      artist: song ? song.artist : '',
      category: song ? song.category : '',
      cached: isCached(item.songId),
      transcoding: activeTranscodes.has(item.songId),
    };
  };

  return {
    current: state.current ? enrichItem(state.current) : null,
    queue: state.queue.map(enrichItem),
    audioMode: state.audioMode,
    lastCommand: state.lastCommand,
    cacheStats: {
      cachedCount: songs.filter((s) => isCached(s.id)).length,
      totalCount: songs.length,
      batchTranscoding,
      activeCount: activeTranscodes.size,
    },
  };
}

function broadcastState() {
  const payload = `data: ${JSON.stringify(getPublicState())}\n\n`;
  for (const res of sseClients) {
    try {
      res.write(payload);
    } catch {
      sseClients.delete(res);
    }
  }
}

function playNextSong() {
  if (state.queue.length > 0) {
    const next = state.queue.shift();
    state.current = {
      uid: next.uid,
      songId: next.songId,
      startedAt: Date.now(),
    };
    // Pre-transcode the new current and next song
    transcodeSong(state.current.songId).catch(() => {});
    if (state.queue.length > 0) {
      transcodeSong(state.queue[0].songId).catch(() => {});
    }
  } else {
    state.current = null;
  }
  broadcastState();
}

// --- HTTP Helpers ---

function sendJson(res, status, data) {
  const body = JSON.stringify(data);
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Cache-Control': 'no-store',
  });
  res.end(body);
}

function readJsonBody(req) {
  return new Promise((resolve, reject) => {
    let raw = '';
    req.on('data', (chunk) => {
      raw += chunk;
      if (raw.length > 1e6) reject(new Error('Body too large'));
    });
    req.on('end', () => {
      try {
        resolve(raw ? JSON.parse(raw) : {});
      } catch (e) {
        reject(e);
      }
    });
    req.on('error', reject);
  });
}

const MIME_TYPES = {
  '.html': 'text/html; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.ico': 'image/x-icon',
};

function serveStatic(req, res, urlPath) {
  const safePath = urlPath === '/' ? '/index.html' : urlPath;
  const target = path.normalize(path.join(PUBLIC_DIR, safePath));
  if (!target.startsWith(PUBLIC_DIR)) {
    res.writeHead(403);
    res.end('Forbidden');
    return;
  }
  if (!fs.existsSync(target) || fs.statSync(target).isDirectory()) {
    res.writeHead(404);
    res.end('Not Found');
    return;
  }
  const ext = path.extname(target).toLowerCase();
  res.writeHead(200, { 'Content-Type': MIME_TYPES[ext] || 'application/octet-stream' });
  fs.createReadStream(target).pipe(res);
}

function serveVideoRange(req, res, filePath) {
  const stat = fs.statSync(filePath);
  const fileSize = stat.size;
  const range = req.headers.range;

  if (range) {
    const parts = range.replace(/bytes=/, '').split('-');
    const start = parseInt(parts[0], 10);
    const end = parts[1] ? parseInt(parts[1], 10) : fileSize - 1;
    if (isNaN(start) || isNaN(end) || start >= fileSize || end >= fileSize) {
      res.writeHead(416, { 'Content-Range': `bytes */${fileSize}` });
      res.end();
      return;
    }
    const chunkSize = end - start + 1;
    res.writeHead(206, {
      'Content-Range': `bytes ${start}-${end}/${fileSize}`,
      'Accept-Ranges': 'bytes',
      'Content-Length': chunkSize,
      'Content-Type': 'video/mp4',
    });
    fs.createReadStream(filePath, { start, end }).pipe(res);
  } else {
    res.writeHead(200, {
      'Content-Length': fileSize,
      'Content-Type': 'video/mp4',
      'Accept-Ranges': 'bytes',
    });
    fs.createReadStream(filePath).pipe(res);
  }
}

// --- HTTP Server ---

const server = http.createServer(async (req, res) => {
  const parsedUrl = new URL(req.url, `http://${req.headers.host || 'localhost'}`);
  const pathname = decodeURIComponent(parsedUrl.pathname);

  try {
    if (req.method === 'GET' && pathname === '/api/songs') {
      return sendJson(res, 200, {
        songs: getPublicSongs(),
        categories: [...new Set(songs.map((s) => s.category))],
      });
    }

    if (req.method === 'GET' && pathname === '/api/state') {
      return sendJson(res, 200, getPublicState());
    }

    if (req.method === 'GET' && pathname === '/api/events') {
      res.writeHead(200, {
        'Content-Type': 'text/event-stream',
        'Cache-Control': 'no-cache',
        Connection: 'keep-alive',
      });
      res.write(`data: ${JSON.stringify(getPublicState())}\n\n`);
      sseClients.add(res);
      req.on('close', () => sseClients.delete(res));
      return;
    }

    if (req.method === 'POST' && pathname === '/api/queue') {
      const body = await readJsonBody(req);
      const song = songMap.get(body.songId);
      if (!song) return sendJson(res, 404, { error: '找不到歌曲' });

      const item = {
        uid: crypto.randomUUID(),
        songId: song.id,
        addedAt: Date.now(),
      };

      // Start background transcoding immediately
      transcodeSong(song.id).catch((err) => {
        console.error(`Transcode error (${song.filename}):`, err.message);
      });

      if (!state.current) {
        state.current = { uid: item.uid, songId: item.songId, startedAt: Date.now() };
      } else if (body.priority === 'next') {
        state.queue.unshift(item);
      } else {
        state.queue.push(item);
      }

      broadcastState();
      return sendJson(res, 200, getPublicState());
    }

    if (req.method === 'POST' && pathname === '/api/queue/reorder') {
      const { uid, action } = await readJsonBody(req);
      if (action === 'clear') {
        state.queue = [];
        broadcastState();
        return sendJson(res, 200, getPublicState());
      }
      const idx = state.queue.findIndex((i) => i.uid === uid);
      if (idx === -1) return sendJson(res, 404, { error: '找不到已點項目' });

      if (action === 'remove') {
        state.queue.splice(idx, 1);
      } else if (action === 'top' && idx > 0) {
        const [item] = state.queue.splice(idx, 1);
        state.queue.unshift(item);
      } else if (action === 'up' && idx > 0) {
        const [item] = state.queue.splice(idx, 1);
        state.queue.splice(idx - 1, 0, item);
      }

      broadcastState();
      return sendJson(res, 200, getPublicState());
    }

    if (req.method === 'POST' && pathname === '/api/player/next') {
      playNextSong();
      return sendJson(res, 200, getPublicState());
    }

    if (req.method === 'POST' && pathname === '/api/player/replay') {
      state.lastCommand = { seq: ++state.commandSeq, type: 'replay' };
      broadcastState();
      return sendJson(res, 200, getPublicState());
    }

    if (req.method === 'POST' && pathname === '/api/player/toggle') {
      state.lastCommand = { seq: ++state.commandSeq, type: 'togglePlay' };
      broadcastState();
      return sendJson(res, 200, getPublicState());
    }

    if (req.method === 'POST' && pathname === '/api/player/audio') {
      const { mode } = await readJsonBody(req);
      if (['left', 'right', 'stereo'].includes(mode)) {
        state.audioMode = mode;
        broadcastState();
      }
      return sendJson(res, 200, getPublicState());
    }

    if (req.method === 'POST' && pathname === '/api/transcode-all') {
      preTranscodeAll();
      return sendJson(res, 200, { started: true, state: getPublicState() });
    }

    if (req.method === 'GET' && pathname.startsWith('/api/video/')) {
      const songId = pathname.replace('/api/video/', '').trim();
      if (!songMap.has(songId)) {
        res.writeHead(404);
        res.end('Song not found');
        return;
      }
      const mp4Path = await transcodeSong(songId);
      return serveVideoRange(req, res, mp4Path);
    }

    if (req.method === 'GET') {
      return serveStatic(req, res, pathname);
    }

    res.writeHead(404);
    res.end('Not Found');
  } catch (err) {
    console.error(err);
    sendJson(res, 500, { error: err.message || 'Internal Server Error' });
  }
});

function getLocalIPs() {
  const ips = [];
  const nets = os.networkInterfaces();
  for (const iface of Object.values(nets)) {
    for (const cfg of iface || []) {
      if (cfg.family === 'IPv4' && !cfg.internal) {
        ips.push(cfg.address);
      }
    }
  }
  return ips;
}

server.listen(PORT, '0.0.0.0', () => {
  console.log(`\n🎤 KTV 點歌系統已啟動！共載入 ${songs.length} 首歌曲`);
  console.log(`   本機開啟: http://localhost:${PORT}`);
  for (const ip of getLocalIPs()) {
    console.log(`   區網遙控: http://${ip}:${PORT}`);
  }
  console.log('');
});
