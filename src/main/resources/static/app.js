// Speech to Text – front end (no build step, plain ES modules).
const $ = (id) => document.getElementById(id);
const api = async (path, opts = {}) => {
  const res = await fetch(path, { headers: { 'Content-Type': 'application/json' }, ...opts });
  if (res.status === 204) return null;
  const body = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error([body.error, ...(body.details || [])].filter(Boolean).join(': ') || res.statusText);
  return body;
};
const toast = (msg) => {
  const t = $('toast');
  t.textContent = msg;
  t.hidden = false;
  clearTimeout(toast.timer);
  toast.timer = setTimeout(() => (t.hidden = true), 2800);
};
const escapeHtml = (s) => s.replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);

// ---------- Tabs ----------
document.querySelectorAll('.tab').forEach((btn) =>
  btn.addEventListener('click', () => {
    document.querySelectorAll('.tab').forEach((b) => {
      b.classList.toggle('active', b === btn);
      b.setAttribute('aria-selected', b === btn);
    });
    $('tab-live').hidden = btn.dataset.tab !== 'live';
    $('tab-history').hidden = btn.dataset.tab !== 'history';
    if (btn.dataset.tab === 'history') loadHistory();
  }),
);

// ---------- Text to speech (browser's built-in engine, no API key) ----------
function speak(text) {
  if (!('speechSynthesis' in window)) return toast('Text-to-speech is not supported in this browser');
  speechSynthesis.cancel();
  const u = new SpeechSynthesisUtterance(text);
  // Devanagari present -> Hindi voice, else Indian English voice.
  u.lang = /[ऀ-ॿ]/.test(text) ? 'hi-IN' : 'en-IN';
  const voice = speechSynthesis.getVoices().find((v) => v.lang === u.lang);
  if (voice) u.voice = voice;
  speechSynthesis.speak(u);
}

// ---------- Live transcription ----------
const state = { recording: false, finals: [], interim: '', startedAt: 0, durationMs: 0, engine: 'gemini-live', stopFn: null };

function render() {
  $('finalText').textContent = state.finals.join(' ');
  $('interimText').textContent = state.interim ? (state.finals.length ? ' ' : '') + state.interim : '';
  const has = state.finals.length > 0 || state.interim;
  $('placeholder').hidden = Boolean(has);
  $('saveBtn').disabled = state.recording || !state.finals.length;
  $('clearBtn').disabled = state.recording || !has;
  $('speakLiveBtn').disabled = !state.finals.length;
  const words = [...state.finals, state.interim].join(' ').trim().split(/\s+/).filter(Boolean).length;
  $('wordCount').textContent = `${words} word${words === 1 ? '' : 's'}`;
}

// Elapsed recording time, counting earlier takes in the same transcript.
const fmt = (ms) => {
  const s = Math.floor(ms / 1000);
  return `${String(Math.floor(s / 60)).padStart(2, '0')}:${String(s % 60).padStart(2, '0')}`;
};
let timerId;
function updateTimer() {
  const running = state.recording ? Date.now() - state.startedAt : 0;
  $('timer').textContent = fmt(state.durationMs + running);
  $('timer').classList.toggle('live', state.recording);
}
function setStatus(text, cls = '') {
  $('status').textContent = text;
  $('status').className = `status ${cls}`;
}
function setRecording(on) {
  state.recording = on;
  $('recordBtn').setAttribute('aria-pressed', on);
  $('recordBtn').querySelector('.label').textContent = on ? 'Stop' : 'Start speaking';
  $('engine').disabled = on;
  $('lang').disabled = on;
  clearInterval(timerId);
  if (on) timerId = setInterval(updateTimer, 250);
  updateTimer();
  render();
}

// Engine 1: Gemini Live through our server's WebSocket proxy.
async function startGemini() {
  const stream = await navigator.mediaDevices.getUserMedia({ audio: { channelCount: 1, echoCancellation: true, noiseSuppression: true } });
  const ctx = new AudioContext();
  await ctx.audioWorklet.addModule('/pcm-worklet.js');
  const source = ctx.createMediaStreamSource(stream);
  const encoder = new AudioWorkletNode(ctx, 'pcm-encoder');
  const ws = new WebSocket(`${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/ws/transcribe`);
  ws.binaryType = 'arraybuffer';
  setStatus('Connecting…');

  encoder.port.onmessage = (e) => ws.readyState === WebSocket.OPEN && ws.send(e.data);
  source.connect(encoder);

  let finished = false;
  const release = () => {
    if (finished) return;
    finished = true;
    source.disconnect();
    stream.getTracks().forEach((t) => t.stop());
    ctx.close();
    if (state.interim) state.finals.push(state.interim.trim()); // keep the last partial if no final came
    state.interim = '';
    setRecording(false);
  };

  ws.onmessage = (e) => {
    const msg = JSON.parse(e.data);
    if (msg.type === 'ready') setStatus('● Listening', 'live');
    else if (msg.type === 'interim') state.interim = msg.text;
    else if (msg.type === 'final') {
      state.finals.push(msg.text.trim());
      state.interim = '';
    } else if (msg.type === 'error') setStatus(msg.text, 'err');
    render();
  };
  ws.onclose = () => {
    release();
    if (!$('status').classList.contains('err')) setStatus('Stopped');
  };
  ws.onerror = () => setStatus('Connection error', 'err');

  return () => {
    source.disconnect(); // stop sending audio
    if (ws.readyState === WebSocket.OPEN) {
      ws.send(JSON.stringify({ type: 'stop' }));
      setStatus('Finishing…');
      setTimeout(() => ws.close(), 1500); // give Gemini a moment to send the last final text
    } else release();
  };
}

// Engine 2: the browser's own speech recognition (Chrome/Edge). No key needed.
function startWebSpeech() {
  const SR = window.SpeechRecognition || window.webkitSpeechRecognition;
  if (!SR) throw new Error('Browser speech recognition is not supported here; use Chrome or Edge');
  const rec = new SR();
  rec.lang = $('lang').value;
  rec.continuous = true;
  rec.interimResults = true;
  let stopping = false;
  rec.onresult = (e) => {
    let interim = '';
    for (let i = e.resultIndex; i < e.results.length; i++) {
      const r = e.results[i];
      if (r.isFinal) state.finals.push(r[0].transcript.trim());
      else interim += r[0].transcript;
    }
    state.interim = interim;
    render();
  };
  rec.onerror = (e) => setStatus(`Speech error: ${e.error}`, 'err');
  rec.onend = () => {
    if (!stopping) return rec.start(); // Chrome ends after silence; keep going until the user stops
    state.interim = '';
    setRecording(false);
    if (!$('status').classList.contains('err')) setStatus('Stopped');
  };
  rec.start();
  setStatus('● Listening', 'live');
  return () => {
    stopping = true;
    rec.stop();
  };
}

$('recordBtn').addEventListener('click', async () => {
  if (state.recording) {
    state.durationMs += Date.now() - state.startedAt;
    state.stopFn?.();
    return;
  }
  state.engine = $('engine').value;
  try {
    state.startedAt = Date.now();
    setRecording(true);
    state.stopFn = state.engine === 'gemini-live' ? await startGemini() : startWebSpeech();
  } catch (err) {
    setRecording(false);
    setStatus(err.name === 'NotAllowedError' ? 'Microphone permission denied' : err.message, 'err');
  }
});

$('engine').addEventListener('change', () => ($('langWrap').hidden = $('engine').value !== 'web-speech'));
$('speakLiveBtn').addEventListener('click', () => speak(state.finals.join(' ')));
$('clearBtn').addEventListener('click', () => {
  Object.assign(state, { finals: [], interim: '', durationMs: 0 });
  $('titleInput').value = '';
  updateTimer();
  setStatus('Idle');
  render();
});
$('saveBtn').addEventListener('click', async () => {
  const content = state.finals.join(' ').trim();
  const title = $('titleInput').value.trim() || content.split(/\s+/).slice(0, 6).join(' ');
  try {
    await api('/api/transcriptions', {
      method: 'POST',
      body: JSON.stringify({
        title,
        content,
        engine: state.engine,
        language: state.engine === 'web-speech' ? $('lang').value : 'auto',
        duration_ms: state.durationMs,
      }),
    });
    toast('Saved to dashboard');
    $('clearBtn').click();
  } catch (err) {
    toast(`Save failed: ${err.message}`);
  }
});

// ---------- Dashboard (CRUD) ----------
const list = { page: 1, limit: 10, q: '', items: [] };

async function loadHistory() {
  try {
    const params = new URLSearchParams({ page: list.page, limit: list.limit, q: list.q });
    const res = await api(`/api/transcriptions?${params}`);
    list.items = res.data;
    const pages = Math.max(1, Math.ceil(res.total / res.limit));
    if (list.page > pages) {
      list.page = pages;
      return loadHistory();
    }
    $('rows').innerHTML = res.data
      .map(
        (t) => `<tr data-id="${t.id}">
          <td>${escapeHtml(t.title)}</td>
          <td class="text" title="${escapeHtml(t.content)}">${escapeHtml(t.content)}</td>
          <td><span class="pill">${escapeHtml(t.engine)}</span></td>
          <td>${t.duration_ms ? `${Math.round(t.duration_ms / 1000)}s` : '–'}</td>
          <td>${new Date(t.created_at).toLocaleString()}</td>
          <td class="row-actions">
            <button class="ghost" data-act="speak" title="Read aloud">🔊</button>
            <button class="ghost" data-act="edit">Edit</button>
            <button class="danger" data-act="delete">Delete</button>
          </td></tr>`,
      )
      .join('');
    $('empty').hidden = res.total > 0;
    $('pageInfo').textContent = `Page ${res.page} of ${pages} · ${res.total} total`;
    $('prevBtn').disabled = res.page <= 1;
    $('nextBtn').disabled = res.page >= pages;
  } catch (err) {
    toast(`Could not load history: ${err.message}`);
  }
}

$('rows').addEventListener('click', async (e) => {
  const btn = e.target.closest('button[data-act]');
  if (!btn) return;
  const id = Number(btn.closest('tr').dataset.id);
  const item = list.items.find((t) => t.id === id);
  if (btn.dataset.act === 'speak') speak(item.content);
  if (btn.dataset.act === 'edit') openDialog(item);
  if (btn.dataset.act === 'delete' && confirm(`Delete “${item.title}”?`)) {
    try {
      await api(`/api/transcriptions/${id}`, { method: 'DELETE' });
      toast('Deleted');
      loadHistory();
    } catch (err) {
      toast(`Delete failed: ${err.message}`);
    }
  }
});

let searchTimer;
$('searchInput').addEventListener('input', (e) => {
  clearTimeout(searchTimer);
  searchTimer = setTimeout(() => {
    list.q = e.target.value.trim();
    list.page = 1;
    loadHistory();
  }, 300);
});
$('prevBtn').addEventListener('click', () => { list.page--; loadHistory(); });
$('nextBtn').addEventListener('click', () => { list.page++; loadHistory(); });
$('newBtn').addEventListener('click', () => openDialog(null));

// Create / edit dialog
let editingId = null;
function openDialog(item) {
  editingId = item ? item.id : null;
  $('dialogTitle').textContent = item ? 'Edit transcription' : 'New transcription';
  const f = $('editForm');
  f.title.value = item ? item.title : '';
  f.content.value = item ? item.content : '';
  $('formError').hidden = true;
  $('editDialog').showModal();
}
$('editForm').addEventListener('submit', async (e) => {
  if (e.submitter?.value !== 'save') return;
  e.preventDefault();
  const f = e.target;
  const body = JSON.stringify({ title: f.title.value, content: f.content.value });
  try {
    if (editingId) await api(`/api/transcriptions/${editingId}`, { method: 'PUT', body });
    else await api('/api/transcriptions', { method: 'POST', body });
    $('editDialog').close();
    toast(editingId ? 'Updated' : 'Created');
    loadHistory();
  } catch (err) {
    $('formError').textContent = err.message;
    $('formError').hidden = false;
  }
});

// ---------- Boot ----------
api('/api/config')
  .then((cfg) => {
    if (!cfg.gemini_enabled) {
      $('engine').value = 'web-speech';
      $('engine').querySelector('option[value="gemini-live"]').disabled = true;
      $('engine').querySelector('option[value="gemini-live"]').textContent = 'Gemini Live (not configured)';
      $('langWrap').hidden = false;
    }
  })
  .catch(() => {});
render();
