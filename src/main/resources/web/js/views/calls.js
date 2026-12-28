// Calls: stored call history with paging and filters, live call updates on the newest page, replay of recordings,
// auto-play of new calls with a priority queue, and following talkgroups.  Calls play on the browser's LEFT and
// RIGHT audio channels (or one channel in mono), and the audio panel shows what each channel plays.  Each channel
// can follow a talkgroup of its own: it then plays only that talkgroup's calls, in order, while the other channel
// carries on with auto-play or follows another talkgroup.
import {API, api, query} from '../api.js';
import {live} from '../live.js';
import {duration, el, identifier, prefs, time} from '../format.js';
import {ColumnEditor, ColumnModel} from '../columns.js';
import {OpusPlayer} from '../opus-player.js';
import {AudioChannel} from '../audio-channels.js';

const PROTOCOLS = ['APCO25', 'APCO25_PHASE2', 'DMR', 'DPMR', 'DSTAR', 'M17', 'NXDN', 'NBFM', 'AM', 'LTR', 'LTR_NET', 'MPT1327', 'PASSPORT', 'YSF'];
const TYPES = ['GROUP', 'PATCH', 'PRIVATE', 'TELEPHONE'];
const QUIET_MS = 1500;

// Narrow screens get the phone layout (see app.css) and their own columns
const PHONE_QUERY = '(max-width: 700px)';
// The audio symbol takes the place of the status and audio columns, leaving the width to the To and From names
const PHONE_COLUMNS = ['audioSymbol', 'start', 'to', 'from'];

// Text presentation selector: keeps phones from drawing these symbols as color emoji
const TEXT = '\uFE0E';

// The audio symbol of each audio state, in the legend's order.  The symbol column and the legend share them.
const AUDIO_SYMBOLS = {
  ready: {symbol: '▶' + TEXT, legend: 'Recording ready to play'},
  left: {symbol: '♪', legend: 'Playing on the left channel'},
  right: {symbol: '♪', legend: 'Playing on the right channel'},
  live: {symbol: '●', legend: 'Live now: tap to listen'},
  quiet: {symbol: '●', legend: 'Live now, quiet'},
  waiting: {symbol: '⏸' + TEXT, legend: 'Waiting to play here'},
  recording: {symbol: '○', legend: 'Recording or saving'},
  dnm: {symbol: '⊘', legend: 'Do Not Monitor'},
  none: {symbol: '', legend: 'No audio'}
};

// Table columns in their default order.  name is shown in the column editor, heading in the table header.  Columns
// with hidden: true are available in the editor but off by default.
const COLUMNS = [
  {id: 'audioSymbol', name: 'Audio (symbol)', heading: '', hidden: true, render: (call, context) => {
    const audio = context.audioState;
    return el('td', {class: 'audio-symbol'}, audio.kind === 'none' ? null : el('span', {
      class: 'audio-symbol-mark ' + audio.kind, role: 'img', 'aria-label': audio.title || audio.text,
      title: audio.title || audio.text, text: AUDIO_SYMBOLS[audio.kind].symbol}));
  }},
  {id: 'status', name: 'Status', heading: '', render: (call) => {
    const active = call.state === 'ACTIVE';
    const quiet = active && call.lastAudioMs > QUIET_MS;
    return el('td', {class: 'state', title: active ? (quiet ? 'In progress, quiet' : 'In progress') : call.state},
      el('span', {class: 'dot'}));
  }},
  {id: 'start', name: 'Start', render: (call) => el('td', {class: 'nowrap', text: time(call.startMs)})},
  {id: 'duration', name: 'Duration', class: 'num', render: (call) => {
    const shown = call.state === 'ACTIVE' ? (call.elapsedMs ?? Math.max(0, Date.now() - call.startMs)) :
      call.durationMs;
    return el('td', {class: 'nowrap num', text: duration(shown)});
  }},
  {id: 'audio', name: 'Audio', render: (call, context) => el('td', {class: 'nowrap audio'}, context.audio)},
  {id: 'download', name: 'Download', heading: '', render: (call, context) => el('td', {class: 'nowrap'},
    context.canDownload && call.audioAvailable && call.id ? el('a', {class: 'download-link',
      href: API + '/calls/' + call.id + '/download', download: '', title: 'Download the recording',
      'aria-label': 'Download the recording', text: '⤓'}) : null)},
  {id: 'to', name: 'To', render: (call, context) => el('td', {class: 'to-cell'}, identifier(call.to),
    context.followable ? el('button', {type: 'button', class: 'follow-button',
      title: 'Follow this talkgroup on one audio channel: that channel plays only its calls, in order, while the ' +
        'other channel carries on', text: 'Follow'}) : null)},
  {id: 'from', name: 'From', render: (call) => el('td', {text: identifier(call.from)})},
  {id: 'talkerAlias', name: 'Talker Alias', render: (call) => el('td', {text: call.talkerAlias || ''})},
  {id: 'type', name: 'Type', render: (call) => el('td', {text: call.type || ''})},
  {id: 'patched', name: 'Patched', render: (call) => el('td', {text: (call.patchedTalkgroups || [])
    .map((patched) => patched.fullyQualified || String(patched.value)).join(', ')})},
  {id: 'protocol', name: 'Protocol', render: (call) =>
    el('td', {text: call.protocol && call.protocol !== 'UNKNOWN' ? call.protocol : ''})},
  {id: 'system', name: 'System', render: (call) => el('td', {text: call.system || ''})},
  {id: 'site', name: 'Site', render: (call) => el('td', {text: call.site || ''})},
  {id: 'channel', name: 'Channel', render: (call) => el('td', {text: call.channel || ''})},
  {id: 'frequency', name: 'Frequency', class: 'num', hidden: true, render: (call) =>
    el('td', {class: 'nowrap num', text: call.frequency > 0 ? (call.frequency / 1e6).toFixed(5) : ''})},
  {id: 'timeslot', name: 'Timeslot', heading: 'TS', class: 'num', hidden: true, render: (call) =>
    el('td', {class: 'num', text: call.timeslot > 0 ? String(call.timeslot) : ''})},
  {id: 'priority', name: 'Priority', class: 'num', hidden: true, render: (call) =>
    el('td', {class: 'num', text: doNotMonitor(call) ? 'DNM' : (call.priority > 0 ? String(call.priority) : ''),
      title: doNotMonitor(call) ? 'Do not monitor' : ''})},
  {id: 'flags', name: 'Flags', heading: '', render: (call) => el('td', {class: 'flags', text: [
    call.encrypted ? 'Encrypted' : null, doNotMonitor(call) ? 'Do not monitor' : null,
    call.duplicate ? 'Duplicate' : null,
    call.state === 'INTERRUPTED' ? 'Interrupted' : null].filter(Boolean).join(', ')})},
  {id: 'recording', name: 'Recording', hidden: true, render: (call) => el('td', {text: call.recording || ''})}
];
const MAX_WAITING = 10;

// Calls of an alias set to Do Not Monitor have priority -1.  The server sends no live audio for them; their
// recordings, when recorded, play only when the user picks them.
function doNotMonitor(call) {
  return !!call && call.priority < 0;
}

// Live audio of the call can be heard: in progress, not encrypted and not Do Not Monitor
function listenable(call) {
  return call.state === 'ACTIVE' && !call.encrypted && !doNotMonitor(call);
}

export function mount(container, toast, me) {
  const canDownload = !!me && me.permissions.includes('audio.download');
  const state = {
    filters: prefs.get('calls.filters', {}),
    pageSize: prefs.get('calls.pageSize', 50),
    pages: [null],        // cursor of each page; page 0 is the newest
    index: 0,
    anchor: null,         // 'until' that keeps the offsets of older pages stable while new calls arrive
    rows: new Map(),      // row key -> {call, tr, live}
    order: [],            // row keys in display order, newest first
    byCallKey: new Map(), // live call key -> row key
    selected: null,
    newCount: 0,
    subscription: null,
    loading: false
  };
  const player = new OpusPlayer();

  // Playback: live calls waiting their turn and auto-play.  What plays, and the talkgroup a channel follows with its
  // own waiting calls, is in each channel.
  const playback = {
    autoplay: prefs.get('calls.autoplay', false),
    continueNewer: prefs.get('calls.continueNewer', false),
    stereo: prefs.get('calls.stereo', true),
    queue: [],             // live calls waiting for a channel that doesn't follow a talkgroup: {callKey, call, ...}
    audioSub: null,        // audio.live with the list's filters: auto-play and calls the user chose to hear
    followSubs: new Map(), // channel index -> {follow, handle}: audio.live for the talkgroup the channel follows
    staleTimer: null,      // after reconnecting: ends playing live calls whose audio didn't come back
    liveSources: new Map(),// call key -> the subscriptions that announced the call ('main' or a channel index)
    manualKeys: new Set()  // call keys the user chose to hear live
  };
  const channelController = {
    skip: (channel) => skip(channel),
    follow: (channel) => {
      if (channel.follow) {
        unfollow(channel);
      } else if (channel.current) {
        startFollow(channel.current.call, channel);
      }
    },
    muteChanged: (channel) => prefs.set('calls.muted.' + channel.name.toLowerCase(), channel.muted),
    recordingEnded: (channel) => recordingEnded(channel),
    canFollow: (call) => hasTalkgroup(call) && !followerOf(call)
  };
  const channels = [new AudioChannel(0, 'LEFT', channelController), new AudioChannel(1, 'RIGHT', channelController)];
  // The audio context starts suspended, and phones suspend it again when the screen locks or another app is in front.
  // Browsers only let a user action (or, in some, returning to a page used before) start it again, so it is resumed
  // on every tap and key press while it isn't running, and when the page is shown again.  New calls wait while it
  // isn't running rather than playing into silence (pump).
  const audioContext = player.ensureContext();
  if (navigator.audioSession) {
    // iPhone: play like a media app, also with the silent switch on
    navigator.audioSession.type = 'playback';
  }
  for (const channel of channels) {
    channel.connect(audioContext);
    channel.setMuted(prefs.get('calls.muted.' + channel.name.toLowerCase(), false));
  }

  // ---- Layout ----
  const field = (name, label, attributes = {}) => el('label', {}, label,
    el('input', Object.assign({name, value: state.filters[name] || ''}, attributes)));
  const choice = (name, label, values) => el('label', {}, label,
    el('select', {name}, el('option', {value: '', text: 'Any'}),
      ...values.map((value) => el('option', {value, text: value, selected: state.filters[name] === value}))));
  const form = el('form', {class: 'filters'},
    field('to', 'To', {placeholder: 'ID or alias'}),
    field('from', 'From', {placeholder: 'radio or alias'}),
    field('talkerAlias', 'Talker alias'),
    field('system', 'System'),
    choice('protocol', 'Protocol', PROTOCOLS),
    choice('type', 'Type', TYPES),
    field('since', 'Since', {type: 'datetime-local', value: localInput(state.filters.since)}),
    field('until', 'Until', {type: 'datetime-local', value: localInput(state.filters.until)}),
    el('div', {class: 'filter-buttons'},
      el('button', {type: 'submit', text: 'Search'}),
      el('button', {type: 'button', class: 'secondary', text: 'Clear', onclick: () => {
        form.querySelectorAll('input').forEach((input) => { input.value = ''; });
        form.querySelectorAll('select').forEach((s) => { s.value = ''; });
        applyFilters();
      }})));
  form.addEventListener('submit', (event) => {
    event.preventDefault();
    applyFilters();
  });

  const liveBadge = el('span', {class: 'live-badge', hidden: true, text: 'Live'});
  const autoplayBox = el('input', {type: 'checkbox', checked: playback.autoplay});
  const continueBox = el('input', {type: 'checkbox', checked: playback.continueNewer});
  const stereoBox = el('input', {type: 'checkbox', checked: playback.stereo});
  const queueInfo = el('span', {class: 'queue-info'});
  const options = el('div', {class: 'playback-options'},
    el('label', {title: 'Play each new call as it arrives.  Calls that arrive while both channels play wait and ' +
      'play next, highest priority first.'}, autoplayBox, 'Auto-play new calls'),
    el('label', {title: 'After a recording finishes, play the next newer recording in the list'}, continueBox,
      'Continue with newer recordings'),
    el('label', {title: 'Play two calls at once, one on the left channel and one on the right.  Off, one call ' +
      'plays at a time on both speakers.'}, stereoBox, 'Stereo: left and right channels'));
  const audioNotice = el('button', {type: 'button', class: 'audio-notice', hidden: true,
    text: 'Audio is paused by the browser.  Tap here to turn it on.'});
  const audioPanel = el('div', {class: 'audio-panel'}, audioNotice,
    el('div', {class: 'audio-panel-bar'},
      el('span', {class: 'audio-panel-title', text: 'Audio'}), queueInfo),
    el('div', {class: 'audio-channels'}, ...channels.map((channel) => channel.view)));
  // Above the table: play the recording newer or older than the selected row, or stop the audio
  const playButtons = el('div', {class: 'play-buttons'},
    el('button', {type: 'button', class: 'secondary', text: '▲ Play newer',
      title: 'Play the recording above the selected call', onclick: () => playNeighbor(-1)}),
    el('button', {type: 'button', class: 'secondary', text: '▼ Play older',
      title: 'Play the recording below the selected call', onclick: () => playNeighbor(1)}),
    el('button', {type: 'button', class: 'secondary', text: 'Stop', title: 'Stop both channels and the ' +
      'waiting calls', onclick: () => stopPlayback()}));
  const followBanner = el('div', {class: 'follow-banner', hidden: true});
  const newBanner = el('button', {class: 'new-banner', type: 'button', hidden: true, onclick: () => loadPage(0)});
  // A phone has its own column choice, with fewer columns by default; the table follows the window's width
  const phone = window.matchMedia(PHONE_QUERY);
  const desktopColumns = new ColumnModel(COLUMNS, 'calls.columns');
  const phoneColumns = new ColumnModel(COLUMNS, 'calls.columns.phone', PHONE_COLUMNS);
  let columns = phone.matches ? phoneColumns : desktopColumns;
  const headerRow = el('tr');
  const tbody = el('tbody');
  const table = el('table', {class: 'calls', tabindex: '0'}, el('thead', {}, headerRow), tbody);
  const columnEditor = new ColumnEditor(columns, 'Calls Columns', headerRow);
  desktopColumns.onChange = phoneColumns.onChange = () => refreshAll();
  const phoneChanged = () => {
    columns = phone.matches ? phoneColumns : desktopColumns;
    columnEditor.setModel(columns);
    refreshAll();
  };
  phone.addEventListener('change', phoneChanged);
  const status = el('span', {class: 'note'});
  const countLabel = el('span', {class: 'call-count', 'aria-live': 'polite'});
  const newer = el('button', {type: 'button', text: '← Newer', onclick: () => loadPage(state.index - 1)});
  const older = el('button', {type: 'button', text: 'Older →', onclick: () => loadPage(state.index + 1)});
  const pageLabel = el('span', {class: 'page-label'});
  const pageSize = el('select', {onchange: () => {
    state.pageSize = Number(pageSize.value);
    prefs.set('calls.pageSize', state.pageSize);
    loadPage(0);
  }}, ...[25, 50, 100, 200].map((size) => el('option', {value: size, text: size + ' per page',
    selected: size === state.pageSize})));

  // On a phone the search and playback options fold away behind this button
  const optionsButton = el('button', {type: 'button', class: 'secondary options-toggle', 'aria-expanded': 'false',
    onclick: () => {
      const open = callsPanel.classList.toggle('options-open');
      optionsButton.setAttribute('aria-expanded', String(open));
    }});
  // Explains the audio symbols while their column is shown; on a phone it folds away with the options
  const legend = el('div', {class: 'audio-legend', hidden: true},
    ...Object.entries(AUDIO_SYMBOLS).map(([kind, {symbol, legend: text}]) => el('span', {class: 'legend-item'},
      el('span', {class: 'audio-symbol-mark ' + kind, 'aria-hidden': 'true', text: symbol || '–'}), text)));
  const callsPanel = el('section', {class: 'panel calls-panel'},
    el('h2', {}, 'Calls ', liveBadge, el('span', {class: 'audio-spacer'}), optionsButton), audioPanel, options,
    legend, form);
  const showLegend = () => {
    legend.hidden = !columns.visible().some((column) => column.id === 'audioSymbol');
  };
  showLegend();
  container.append(
    followBanner,
    callsPanel,
    el('section', {class: 'panel'},
      el('div', {class: 'pager'}, newer, pageLabel, older, pageSize, countLabel, status, playButtons,
        columnEditor.button),
      newBanner,
      el('div', {class: 'table-wrap'}, table)));

  table.addEventListener('keydown', (event) => {
    if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
      event.preventDefault();
      move(event.key === 'ArrowDown' ? 1 : -1);
    } else if (event.key === 'Enter' && state.selected) {
      activate(state.selected);
    }
  });

  player.onStateChange = () => refreshAll();
  player.onFinished = (callKey) => {
    const channel = channels.find((c) => c.current && c.current.kind === 'live' && c.current.callKey === callKey);
    if (channel) {
      channel.stop();
      pump();
    }
  };
  autoplayBox.addEventListener('change', async () => {
    playback.autoplay = autoplayBox.checked;
    if (playback.autoplay && !(await enableAudio())) {
      autoplayBox.checked = playback.autoplay = false;
    }
    prefs.set('calls.autoplay', playback.autoplay);
    updateAudioSubscription();
    showQueue();
    showAudioNotice();
  });
  continueBox.addEventListener('change', () => {
    playback.continueNewer = continueBox.checked;
    prefs.set('calls.continueNewer', playback.continueNewer);
  });
  stereoBox.addEventListener('change', () => {
    playback.stereo = stereoBox.checked;
    prefs.set('calls.stereo', playback.stereo);
    applyStereo();
    pump();
  });

  // ---- Filters and paging ----
  function applyFilters() {
    const data = new FormData(form);
    const filters = {};
    for (const [name, value] of data.entries()) {
      if (value) {
        filters[name] = (name === 'since' || name === 'until') ? new Date(value).toISOString() : value.trim();
      }
    }
    state.filters = filters;
    prefs.set('calls.filters', filters);
    showOptionsButton();
    loadPage(0);
  }

  function showOptionsButton() {
    const count = Object.keys(state.filters).length;
    optionsButton.textContent = count ? 'Search (' + count + ' filter' + (count === 1 ? '' : 's') + ')' :
      'Search & options';
  }

  // The list's filters
  function activeFilters() {
    return state.filters;
  }

  // ---- Call count: all stored calls, or those that match the search ----
  let countTimer = null;
  let countRequest = 0;

  async function loadCount() {
    clearTimeout(countTimer);
    countTimer = null;
    const request = ++countRequest;
    const filters = activeFilters();
    const filtered = Object.values(filters).some((value) => value !== undefined && value !== null && value !== '');
    try {
      const result = await api('GET', '/calls/count' + query(filters));
      if (request !== countRequest) {
        return;
      }
      const number = result.count.toLocaleString();
      countLabel.textContent = filtered ?
        number + (result.count === 1 ? ' matching call' : ' matching calls') :
        number + (result.count === 1 ? ' call' : ' calls') + ' in the database';
      countLabel.title = filtered ? 'Calls that match the search' : 'All stored calls';
    } catch (e) {
      if (request === countRequest) {
        countLabel.textContent = '';
      }
    }
  }

  // New calls are stored often, so the count is read again at most every few seconds
  function scheduleCount() {
    if (!countTimer) {
      countTimer = setTimeout(loadCount, 3000);
    }
  }

  async function loadPage(index) {
    if (index < 0 || index >= state.pages.length || state.loading) {
      return;
    }
    state.loading = true;
    status.textContent = 'Loading…';
    const filters = activeFilters();
    if (index === 0) {
      loadCount();
      state.pages = [null];
      // Older pages list calls up to this moment, so calls arriving later don't shift them
      state.anchor = filters.until || new Date().toISOString();
    }
    try {
      const params = Object.assign({}, filters, {limit: state.pageSize, cursor: state.pages[index]});
      if (index > 0) {
        params.until = state.anchor;
      }
      const page = await api('GET', '/calls' + query(params));
      state.index = index;
      state.pages.length = index + 1;
      if (page.nextCursor) {
        state.pages.push(page.nextCursor);
      }
      showRows(page.items);
      state.newCount = 0;
      newBanner.hidden = true;
      status.textContent = page.items.length ? '' : 'No calls';
      updateLive();
    } catch (e) {
      status.textContent = '';
      toast(e.message, true);
    } finally {
      state.loading = false;
      pageLabel.textContent = 'Page ' + (state.index + 1);
      newer.disabled = state.index === 0;
      older.disabled = state.index + 1 >= state.pages.length;
    }
  }

  // ---- Live call updates (newest page, no 'until' filter) ----
  function liveActive() {
    return state.index === 0 && !activeFilters().until;
  }

  function liveParams() {
    const {to, toValue, from, system, protocol, type, since} = activeFilters();
    return {to, toValue, from, system, protocol, type, since, progressIntervalMs: 1000};
  }

  async function updateLive() {
    if (state.subscription) {
      state.subscription.update(liveParams());
    } else {
      state.subscription = await live.subscribe('calls', liveParams(), {
        json: onLive,
        error: (message) => toast(message.detail || message.title, true),
        resubscribed: () => loadPage(state.index)
      });
    }
    liveBadge.hidden = !liveActive();
  }

  function onLive(data) {
    switch (data.type) {
      case 'call.snapshot':
        data.calls.forEach((call) => upsert(call, liveActive()));
        break;
      case 'call.started':
        if (liveActive()) {
          upsert(data.call, true);
        } else if (!state.byCallKey.get(data.call.callKey)) {
          state.newCount++;
          newBanner.textContent = state.newCount + ' new call' + (state.newCount === 1 ? '' : 's') +
            ' — show the newest';
          newBanner.hidden = false;
        }
        break;
      case 'call.updated':
        upsert(data.call, false);
        break;
      case 'call.ended':
        if (data.audioMs !== undefined && data.audioMs !== null) {
          data.call.audioMs = data.audioMs;
        }
        upsert(data.call, false);
        break;
      case 'call.progress':
        progress(data);
        break;
      case 'call.stored':
        stored(data.callKey, data.id);
        scheduleCount();
        break;
      case 'call.removed': {
        const key = state.byCallKey.get(data.callKey);
        if (key && state.rows.get(key).live) {
          removeRow(key);
        }
        break;
      }
    }
  }

  // ---- Rows ----
  function keyOf(call) {
    return call.id ? 'i' + call.id : 'k' + call.callKey;
  }

  function showRows(calls) {
    tbody.replaceChildren();
    state.rows.clear();
    state.order = [];
    state.byCallKey.clear();
    for (const call of calls) {
      const key = keyOf(call);
      const row = {call, tr: null, live: false};
      row.tr = buildRow(key, row);
      state.rows.set(key, row);
      state.order.push(key);
      tbody.append(row.tr);
    }
    if (state.selected && state.rows.has(state.selected)) {
      state.rows.get(state.selected).tr.classList.add('selected');
    } else {
      state.selected = null;
    }
  }

  // Updates the row of a call, or adds it at the top when prepend is true
  function upsert(call, prepend) {
    let key = call.callKey ? state.byCallKey.get(call.callKey) : null;
    if (!key && call.id && state.rows.has('i' + call.id)) {
      key = 'i' + call.id;
    }
    if (!key && state.rows.has(keyOf(call))) {
      key = keyOf(call);
    }
    if (key) {
      const row = state.rows.get(key);
      row.call = Object.assign({}, row.call, call, {audioMs: call.audioMs ?? row.call.audioMs,
        elapsedMs: call.state === 'ACTIVE' ? row.call.elapsedMs : undefined,
        id: call.id ?? row.call.id});
      if (call.callKey) {
        state.byCallKey.set(call.callKey, key);
      }
      refresh(key);
      return;
    }
    if (!prepend) {
      return;
    }
    key = keyOf(call);
    const row = {call, tr: null, live: true};
    row.tr = buildRow(key, row);
    state.rows.set(key, row);
    state.order.unshift(key);
    state.byCallKey.set(call.callKey, key);
    tbody.prepend(row.tr);
    row.tr.classList.add('arrived');
    // The newest page keeps at most two pages of rows
    while (state.order.length > state.pageSize * 2) {
      removeRow(state.order[state.order.length - 1]);
    }
    status.textContent = '';
  }

  function progress(data) {
    const key = state.byCallKey.get(data.callKey) || (data.id ? 'i' + data.id : null);
    const row = key && state.rows.get(key);
    if (row) {
      row.call.audioMs = data.audioMs;
      row.call.elapsedMs = data.elapsedMs;
      row.call.lastAudioMs = data.lastAudioMs;
      if (data.id) {
        row.call.id = data.id;
      }
      refresh(key);
    }
  }

  function stored(callKey, id) {
    const key = state.byCallKey.get(callKey);
    if (!key) {
      return;
    }
    const row = state.rows.get(key);
    row.call.id = id;
    const newKey = 'i' + id;
    if (newKey !== key) {
      state.rows.delete(key);
      state.rows.set(newKey, row);
      state.order[state.order.indexOf(key)] = newKey;
      state.byCallKey.set(callKey, newKey);
      row.tr.dataset.key = newKey;
      if (state.selected === key) {
        state.selected = newKey;
      }
      for (const channel of channels) {
        if (channel.lastPlayedKey === key) {
          channel.lastPlayedKey = newKey;
        }
      }
    }
    refresh(newKey);
  }

  function removeRow(key) {
    const row = state.rows.get(key);
    if (row) {
      row.tr.remove();
      state.rows.delete(key);
      state.order.splice(state.order.indexOf(key), 1);
      if (row.call.callKey) {
        state.byCallKey.delete(row.call.callKey);
      }
      if (state.selected === key) {
        state.selected = null;
      }
    }
  }

  function buildRow(key, row) {
    const tr = el('tr', {'data-key': key, onclick: (event) => {
      const current = state.rows.get(tr.dataset.key);
      if (event.target.closest('.download-link')) {
        // The browser downloads the file; the row doesn't play it
        return;
      }
      if (event.target.closest('.follow-button')) {
        // Follow button in the To column: the channel that plays or last played the talkgroup follows it
        if (current) {
          startFollow(current.call, null);
        }
        return;
      }
      select(tr.dataset.key);
      activate(tr.dataset.key);
    }});
    fill(tr, row.call);
    return tr;
  }

  function refresh(key) {
    const row = state.rows.get(key);
    if (row) {
      fill(row.tr, row.call);
      let freed = false;
      for (const channel of channels) {
        if (channel.updateCall(key, row.call.callKey, row.call)) {
          if (liveWithoutAudio(channel)) {
            stopChannel(channel);
            freed = true;
          } else {
            channel.update();
          }
        }
      }
      if (freed) {
        pump();
      }
    }
  }

  // A channel waiting for live audio that won't come: the call became Do Not Monitor, or it ended before any of its
  // audio arrived.  Without this the channel would wait in silence until Skip.
  function liveWithoutAudio(channel) {
    const current = channel.current;
    if (!current || current.kind !== 'live') {
      return false;
    }
    return doNotMonitor(current.call) ||
      (current.call.state && current.call.state !== 'ACTIVE' && !playback.liveSources.has(current.callKey));
  }

  function refreshAll() {
    showLegend();
    for (const key of state.order) {
      refresh(key);
    }
  }

  function fill(tr, call) {
    const active = call.state === 'ACTIVE';
    const quiet = active && call.lastAudioMs > QUIET_MS;
    const playing = channelOf(tr.dataset.key, call.callKey);
    const followable = hasTalkgroup(call) && !followerOf(call);
    tr.classList.toggle('active', active);
    tr.classList.toggle('quiet', quiet);
    tr.classList.toggle('playing', !!playing);
    const audioState = audioStateOf(call, playing);
    const context = {followable, canDownload, audioState, audio: audioCell(audioState)};
    tr.replaceChildren(...columns.visible().map((column) => column.render(call, context)));
  }

  // The audio cell keeps the width of its widest label, so the table doesn't change its layout as a call starts or
  // stops playing
  const AUDIO_LABELS = [['audio-action playing', '♪ Playing'], ['audio-action playing', '♪ Left'],
    ['audio-action playing', '♪ Right'], ['audio-action', '▶ Play'],
    ['audio-action live', '⏸ Waiting'], ['audio-action live', '● Live now'], ['note', 'Recording…'],
    ['note', 'Saving…'], ['note', 'No audio'], ['note', 'DNM']];

  function audioCell(audio) {
    return el('span', {class: 'audio-cell'}, el('span', {class: audio.cls, title: audio.title, text: audio.text}),
      ...AUDIO_LABELS.map(([cls, text]) => el('span', {class: cls + ' audio-sizer', text,
        'aria-hidden': 'true'})));
  }

  // What the call's audio is doing here: kind (one of AUDIO_SYMBOLS), the audio column's label and its class, and a
  // tooltip
  function audioStateOf(call, playing) {
    if (playing) {
      // The channel that plays the call, in its panel color
      const side = playing.name === 'RIGHT' ? 'right' : 'left';
      return {kind: side, cls: 'audio-action playing ' + side,
        title: 'Playing on the ' + (playback.stereo ? playing.name.toLowerCase() + ' channel' : 'audio channel'),
        text: playback.stereo ? (side === 'right' ? '♪ Right' : '♪ Left') : '♪ Playing'};
    }
    if (call.audioAvailable && call.id) {
      return {kind: 'ready', cls: 'audio-action', title: 'Recording ready to play', text: '▶ Play'};
    }
    if (call.state === 'ACTIVE' && doNotMonitor(call)) {
      return {kind: 'dnm', cls: 'note', text: 'DNM',
        title: 'Do Not Monitor: live audio isn’t sent for these calls.  Its recording, if recorded, can be played ' +
          'when the call ends.'};
    }
    if (listenable(call)) {
      // A call happening now that this browser isn't playing: tap the row to hear it live
      if (player.isHeld(call.callKey)) {
        return {kind: 'waiting', cls: 'audio-action live', text: '⏸ Waiting',
          title: 'Happening now, waiting to play here next'};
      }
      return {kind: call.lastAudioMs > QUIET_MS ? 'quiet' : 'live', cls: 'audio-action live', text: '● Live now',
        title: 'Happening now and not playing here.  Click to listen live.'};
    }
    if (call.recording === 'RECORDING' || call.recording === 'RECORDED') {
      return {kind: 'recording', cls: 'note', text: call.recording === 'RECORDING' ? 'Recording…' : 'Saving…'};
    }
    return {kind: 'none', cls: 'note', text: 'No audio'};
  }

  function select(key) {
    if (state.selected && state.rows.has(state.selected)) {
      state.rows.get(state.selected).tr.classList.remove('selected');
    }
    state.selected = key;
    const row = state.rows.get(key);
    if (row) {
      row.tr.classList.add('selected');
      row.tr.scrollIntoView({block: 'nearest'});
    }
  }

  // Moves the selection with the arrow keys
  function move(step) {
    const index = state.selected ? state.order.indexOf(state.selected) : -1;
    const next = index + step;
    if (next >= 0 && next < state.order.length) {
      select(state.order[next]);
    }
  }

  // ---- Playback ----
  function activeChannels() {
    return playback.stereo ? channels : channels.slice(0, 1);
  }

  // The channel that plays the row or live call, or null
  function channelOf(key, callKey) {
    return channels.find((channel) => channel.isPlaying(key, callKey)) || null;
  }

  // The channel for a call the user chose: a recording replaces the recording that plays, so the arrows step through
  // recordings on one channel.  Otherwise an idle channel, then the channel replaying a recording, then the left.
  // Channels that don't follow a talkgroup come first.
  function pickChannel(kind) {
    const active = activeChannels();
    const free = active.filter((channel) => !channel.follow);
    const replaying = active.find((channel) => channel.current && channel.current.kind === 'recording');
    if (kind === 'recording' && replaying) {
      return replaying;
    }
    return free.find((channel) => channel.isIdle()) || replaying || free[0] ||
      active.find((channel) => channel.isIdle()) || active[0];
  }

  // Mono plays the left channel on both speakers and leaves the right channel unused
  function applyStereo() {
    channels[0].setPan(playback.stereo ? -1 : 0);
    channels[0].tag.textContent = playback.stereo ? 'LEFT' : 'MONO';
    channels[1].setPan(1);
    channels[1].view.hidden = !playback.stereo;
    if (!playback.stereo) {
      unfollow(channels[1]);
      stopChannel(channels[1]);
    }
    refreshAll();
  }

  // Plays the chosen call: its recording, or its live audio while it is in progress.  The user's choice takes a
  // channel; waiting calls keep waiting and play afterwards.
  async function activate(key) {
    const row = state.rows.get(key);
    if (!row) {
      return;
    }
    const call = row.call;
    const playing = channelOf(key, call.callKey);
    if (call.audioAvailable && call.id) {
      if (await enableAudio(false)) {
        playRecording(key, playing || pickChannel('recording'));
      }
    } else if (playing && playing.current.kind === 'live') {
      skip(playing);
    } else if (listenable(call)) {
      if (playing) {
        skip(playing);
      } else if (await enableAudio(true)) {
        playback.manualKeys.add(call.callKey);
        await updateAudioSubscription();
        playLive(call.callKey, key, pickChannel('live'));
      }
    } else if (call.state === 'ACTIVE' && doNotMonitor(call)) {
      toast('Live audio isn’t sent for Do Not Monitor calls');
    } else {
      toast('This call has no recording');
    }
  }

  // Plays a recording: a row's, or a call that isn't in the list (a followed talkgroup's newer recording)
  function playRecording(key, channel, call = state.rows.get(key).call) {
    stopChannel(channel);
    channel.playRecording(key, call);
    notePlayed(channel, call);
    if (state.rows.has(key)) {
      select(key);
    }
    refreshAll();
    showQueue();
  }

  function playLive(callKey, key, channel, call = null) {
    stopChannel(channel);
    const other = channelOf(null, callKey);
    if (other) {
      stopChannel(other);
    }
    playback.queue = playback.queue.filter((item) => item.callKey !== callKey);
    const row = key && state.rows.get(key);
    channel.playLive(key, callKey, row ? row.call : (call || {callKey}));
    notePlayed(channel, row ? row.call : call);
    player.play(callKey, channel.input);
    if (row) {
      select(key);
    }
    refreshAll();
    showQueue();
  }

  // Ends what the channel plays without starting anything
  function stopChannel(channel) {
    const current = channel.stop();
    if (current && current.kind === 'live') {
      player.discard(current.callKey);
    }
  }

  function recordingEnded(channel) {
    channel.stop();
    // A channel that follows a talkgroup carries on with its newer recordings (in pump)
    if (!channel.follow && playback.continueNewer && playNewerRecording(channel)) {
      return;
    }
    pump();
  }

  // Fills idle channels.  A channel that follows a talkgroup plays its newer recordings while catching up, then its
  // live calls one at a time, in order.  The other channels play waiting live calls, highest priority first.
  function pump() {
    if (!audioRunning()) {
      // Calls wait until the browser lets audio play again
      showAudioNotice();
      refreshAll();
      showQueue();
      return;
    }
    for (const channel of activeChannels()) {
      if (!channel.isIdle()) {
        continue;
      }
      if (channel.follow) {
        if (channel.follow.catchUp) {
          catchUp(channel);
          continue;
        }
        while (channel.isIdle() && channel.followQueue.length) {
          const next = channel.followQueue.shift();
          if (player.isHeld(next.callKey)) {
            playLive(next.callKey, state.byCallKey.get(next.callKey), channel, next.call);
          }
        }
      } else {
        while (channel.isIdle() && playback.queue.length) {
          const next = playback.queue.shift();
          if (player.isHeld(next.callKey)) {
            playLive(next.callKey, state.byCallKey.get(next.callKey), channel, next.call);
          }
        }
      }
    }
    refreshAll();
    showQueue();
  }

  function skip(channel) {
    stopChannel(channel);
    if (channel.follow) {
      channel.follow.catchUp = false;
    }
    pump();
  }

  // Stops both channels and the waiting calls.  Channels keep following their talkgroups, from their next call.
  function stopPlayback() {
    channels.forEach(stopChannel);
    for (const item of playback.queue) {
      player.discard(item.callKey);
    }
    playback.queue = [];
    for (const channel of channels) {
      for (const item of channel.followQueue) {
        player.discard(item.callKey);
      }
      channel.followQueue = [];
      if (channel.follow) {
        channel.follow.catchUp = false;
      }
    }
    playback.manualKeys.clear();
    updateAudioSubscription();
    refreshAll();
    showQueue();
  }

  // Plays the next newer recording after the last one the channel played.  Returns false when there is none.
  function playNewerRecording(channel) {
    const index = channel.lastPlayedKey ? state.order.indexOf(channel.lastPlayedKey) : -1;
    for (let next = index - 1; next >= 0; next--) {
      const call = state.rows.get(state.order[next]).call;
      if (call.audioAvailable && call.id && call.state !== 'ACTIVE' && !doNotMonitor(call)) {
        playRecording(state.order[next], channel);
        return true;
      }
    }
    return false;
  }

  // Newer and Older buttons: the newer (-1) or older (+1) recording next to the selection
  async function playNeighbor(step) {
    const index = state.selected ? state.order.indexOf(state.selected) : -1;
    for (let next = index + step; next >= 0 && next < state.order.length; next += step) {
      const call = state.rows.get(state.order[next]).call;
      if (call.audioAvailable && call.id) {
        if (await enableAudio(false)) {
          playRecording(state.order[next], pickChannel('recording'));
        }
        return;
      }
    }
  }

  // ---- Live audio: auto-play, following and listening ----
  // Resumes audio from a user action.  Live audio also needs WebCodecs; recordings play without it.
  async function enableAudio(liveAudio = true) {
    if (liveAudio && !OpusPlayer.supported()) {
      // Browsers only decode audio on secure pages: HTTPS, or the sdrtrunk computer itself
      toast(window.isSecureContext ? 'This browser can’t decode live audio (WebCodecs is needed)' :
        'Live audio needs HTTPS when you aren’t on the sdrtrunk computer.  Turn on HTTPS in sdrtrunk’s web server ' +
        'settings and open this page with https://', true);
      return false;
    }
    await player.resume();
    return true;
  }

  function audioParams() {
    const {to, toValue, from, system, protocol, type} = activeFilters();
    return {to, toValue, from, system, protocol, type};
  }

  // Keeps the audio.live subscriptions open while anything needs live audio: one with the list's filters for auto-play
  // and the calls the user chose to hear, and one for the talkgroup each channel follows
  async function updateAudioSubscription() {
    if (!playback.autoplay && playback.manualKeys.size === 0) {
      if (playback.audioSub) {
        closeSource('main', playback.audioSub);
        playback.audioSub = null;
      }
      for (const item of playback.queue) {
        player.discard(item.callKey);
      }
      playback.queue = [];
    } else if (playback.audioSub) {
      playback.audioSub.update(audioParams());
    } else {
      const handle = await live.subscribe('audio.live', audioParams(), audioHandler('main'));
      if (playback.audioSub) {
        handle.close();
      } else {
        playback.audioSub = handle;
      }
    }

    for (const channel of channels) {
      const entry = playback.followSubs.get(channel.index);
      if (entry && entry.follow !== channel.follow) {
        playback.followSubs.delete(channel.index);
        if (entry.handle) {
          closeSource(channel.index, entry.handle);
        } else {
          entry.closed = true;
        }
      }
      if (channel.follow && !playback.followSubs.has(channel.index)) {
        const {value, protocol, system} = channel.follow;
        const created = {follow: channel.follow, handle: null, closed: false};
        playback.followSubs.set(channel.index, created);
        created.handle = await live.subscribe('audio.live', {toValue: value, protocol, system},
          audioHandler(channel.index));
        if (created.closed) {
          closeSource(channel.index, created.handle);
        }
      }
    }
  }

  function audioHandler(source) {
    return {
      json: (data) => onAudio(data, source),
      binary: (view, buffer) => player.frame(view, buffer),
      error: (message) => toast(message.detail || message.title, true)
    };
  }

  // ---- Live connection lost and back (a phone's screen locked, the network dropped) ----
  // Audio that ended while the connection was down never sends its audio.end, so the live calls known before can't be
  // trusted.  Calls waiting to play are dropped: if they are still going, the server announces them again with their
  // next frame.  A call that plays keeps playing: one still going gets a new audio.start and carries on, one that
  // ended is stopped when the reloaded calls list shows it ended (refresh), or, for a call no longer in the list,
  // when no audio has come for it shortly after reconnecting.
  const STALE_LIVE_MS = 5000;
  let connected = null;

  function connectionChanged(now) {
    const was = connected;
    connected = now;
    if (was === null || was === now) {
      return;
    }
    if (!now) {
      clearTimeout(playback.staleTimer);
      for (const callKey of [...playback.liveSources.keys()]) {
        playback.liveSources.delete(callKey);
        if (!channelOf(null, callKey)) {
          player.discard(callKey);
          playback.manualKeys.delete(callKey);
        }
      }
      playback.queue = playback.queue.filter((item) => channelOf(null, item.callKey));
      for (const channel of channels) {
        channel.followQueue = channel.followQueue.filter((item) => channelOf(null, item.callKey));
      }
      refreshAll();
      showQueue();
    } else {
      clearTimeout(playback.staleTimer);
      playback.staleTimer = setTimeout(endStaleLive, STALE_LIVE_MS);
    }
  }

  function endStaleLive() {
    for (const channel of channels) {
      const current = channel.current;
      if (current && current.kind === 'live' && !playback.liveSources.has(current.callKey) &&
        !state.byCallKey.has(current.callKey)) {
        // Plays out what it has, then the channel moves on (onFinished)
        player.ended(current.callKey);
      }
    }
  }

  // Closes a subscription.  Its calls that no other subscription brings end: a call that plays plays out what it has,
  // a waiting call is dropped.
  function closeSource(source, handle) {
    handle.close();
    for (const [callKey, sources] of playback.liveSources) {
      if (sources.delete(source) && sources.size === 0) {
        playback.liveSources.delete(callKey);
        if (channelOf(null, callKey)) {
          player.ended(callKey);
        } else {
          player.discard(callKey);
        }
      }
    }
  }

  // A call can come from more than one subscription, for example when auto-play's filters and a followed talkgroup
  // both match it.  The player drops the repeated frames; the call starts with the first audio.start and ends with
  // the last audio.end.
  function onAudio(data, source) {
    const callKey = data.callKey;
    if (data.type === 'audio.start') {
      const sources = playback.liveSources.get(callKey);
      if (sources) {
        sources.add(source);
        return;
      }
      playback.liveSources.set(callKey, new Set([source]));
      const playingOn = channelOf(null, callKey);
      const follower = followerOf(data.call);
      if (playback.manualKeys.has(callKey) || playingOn) {
        player.hold(callKey);
        if (playingOn) {
          player.play(callKey, playingOn.input);
        }
      } else if (follower) {
        player.hold(callKey);
        follower.followQueue.push({callKey, call: data.call, startMs: data.call.startMs});
        while (follower.followQueue.length > MAX_WAITING) {
          player.discard(follower.followQueue.shift().callKey);
        }
        pump();
      } else if (playback.autoplay) {
        player.hold(callKey);
        playback.queue.push({callKey, call: data.call, priority: priorityOf(data.call), startMs: data.call.startMs});
        // Highest priority first (1 is highest, 100 the default), then in the order they started
        playback.queue.sort((a, b) => a.priority - b.priority || a.startMs - b.startMs);
        while (playback.queue.length > MAX_WAITING) {
          player.discard(playback.queue.pop().callKey);
        }
        pump();
      }
      refreshAll();
      showQueue();
    } else if (data.type === 'audio.end') {
      const sources = playback.liveSources.get(callKey);
      if (sources) {
        sources.delete(source);
        if (sources.size) {
          return;
        }
        playback.liveSources.delete(callKey);
      }
      player.ended(callKey);
      playback.manualKeys.delete(callKey);
    }
  }

  function priorityOf(call) {
    return call && call.priority > 0 ? call.priority : 100;
  }

  function showQueue() {
    const waiting = playback.queue.filter((item) => player.isHeld(item.callKey)).length;
    const parts = [playback.autoplay ? 'Auto-play' : '', waiting ? waiting + ' waiting' : ''];
    for (const channel of activeChannels()) {
      if (channel.follow) {
        const held = channel.followQueue.filter((item) => player.isHeld(item.callKey)).length;
        parts.push(channelLabel(channel) + ' follows ' + channel.follow.label +
          (held ? ' (' + held + ' waiting)' : ''));
      }
    }
    queueInfo.textContent = parts.filter(Boolean).join(' · ');
    showFollows();
  }

  // ---- Audio paused by the browser ----
  function audioRunning() {
    return audioContext.state === 'running';
  }

  // The notice shows while audio is paused and something wants to play: auto-play, a followed talkgroup or a waiting
  // call
  function showAudioNotice() {
    const wanted = playback.autoplay || playback.followSubs.size > 0 || playback.queue.length > 0 ||
      playback.manualKeys.size > 0;
    audioNotice.hidden = audioRunning() || !wanted;
  }

  function unlockAudio() {
    if (!audioRunning()) {
      player.resume().catch(() => {
        // Still not allowed: the next tap tries again
      });
    }
  }

  // ---- Following talkgroups: one per channel ----
  function hasTalkgroup(call) {
    return !!call && !!call.to && call.to.value !== null && call.to.value !== undefined;
  }

  // True when the call is to the talkgroup, or patches it in, on the same protocol and system
  function followMatches(follow, call) {
    if (!call || call.protocol !== follow.protocol || (call.system || null) !== (follow.system || null)) {
      return false;
    }
    return (call.to && call.to.value === follow.value) ||
      (call.patchedTalkgroups || []).some((patched) => patched.value === follow.value);
  }

  function talkgroupOf(call) {
    return {value: call.to.value, protocol: call.protocol, system: call.system || null};
  }

  // The channel that follows the call's talkgroup, or null
  function followerOf(call) {
    return call ? activeChannels().find((channel) => channel.follow && followMatches(channel.follow, call)) || null :
      null;
  }

  function channelLabel(channel) {
    return playback.stereo ? (channel.name === 'RIGHT' ? 'Right' : 'Left') : 'Audio';
  }

  // The channel for a talkgroup chosen in the list: the channel that plays it or played it last, then an idle
  // channel, then any channel that doesn't follow a talkgroup, then the channel that has followed one longest
  function followChannel(call) {
    const active = activeChannels();
    const free = active.filter((channel) => !channel.follow);
    const talkgroup = talkgroupOf(call);
    return free.find((channel) => channel.current && followMatches(talkgroup, channel.current.call)) ||
      free.find((channel) => channel.isIdle() && followMatches(talkgroup, channel.lastCall)) ||
      free.find((channel) => channel.isIdle()) || free[0] ||
      active.slice().sort((a, b) => a.follow.sinceMs - b.follow.sinceMs)[0];
  }

  // Remembers the last call a following channel played, where it carries on from
  function notePlayed(channel, call) {
    if (channel.follow && call && followMatches(channel.follow, call)) {
      channel.follow.lastStartMs = call.startMs;
      channel.follow.lastId = call.id || 0;
      if (call.callKey) {
        channel.follow.played.add(call.callKey);
      }
    }
  }

  async function startFollow(call, channel) {
    if (!hasTalkgroup(call)) {
      toast('This call has no talkgroup to follow', true);
      return;
    }
    if (!(await enableAudio())) {
      return;
    }
    channel = channel || followChannel(call);
    unfollow(channel);
    const follow = Object.assign(talkgroupOf(call), {label: call.to.alias || call.to.formatted, to: call.to,
      catchUp: true, lastStartMs: call.startMs, lastId: call.id || 0, played: new Set(), sinceMs: Date.now(),
      fetching: false});
    channel.setFollow(follow);
    // Waiting live calls of the talkgroup move to this channel
    const moved = playback.queue.filter((item) => followMatches(follow, item.call));
    playback.queue = playback.queue.filter((item) => !moved.includes(item));
    channel.followQueue = moved.sort((a, b) => a.startMs - b.startMs);
    await updateAudioSubscription();

    // Start from the chosen call: carry on with it if this channel plays it, else its recording or its live audio.
    // Then the newer recordings, then live calls as they arrive.
    const key = state.rows.has(keyOf(call)) ? keyOf(call) : (state.byCallKey.get(call.callKey) || keyOf(call));
    const latest = state.rows.has(key) ? state.rows.get(key).call : call;
    if (channel.isPlaying(key, latest.callKey)) {
      follow.catchUp = channel.current.kind === 'recording';
      notePlayed(channel, latest);
    } else if (latest.audioAvailable && latest.id) {
      playRecording(key, channel, latest);
    } else if (listenable(latest)) {
      follow.catchUp = false;
      const other = channelOf(null, latest.callKey);
      if (other) {
        stopChannel(other);
      }
      playLive(latest.callKey, state.rows.has(key) ? key : null, channel, latest);
    } else {
      stopChannel(channel);
      pump();
    }
    refreshAll();
    showQueue();
  }

  function unfollow(channel) {
    if (!channel.follow) {
      return;
    }
    channel.setFollow(null);
    for (const item of channel.followQueue) {
      if (!channelOf(null, item.callKey)) {
        player.discard(item.callKey);
      }
    }
    channel.followQueue = [];
    updateAudioSubscription();
    pump();
  }

  // The following channel's next newer recording of its talkgroup, read from the server since the list may not show
  // the talkgroup.  None left: it plays live calls from now on.
  async function catchUp(channel) {
    const follow = channel.follow;
    if (follow.fetching) {
      return;
    }
    follow.fetching = true;
    let next = null;
    try {
      const page = await api('GET', '/calls' + query({toValue: follow.value, protocol: follow.protocol,
        system: follow.system || undefined, since: new Date(follow.lastStartMs).toISOString(), limit: 100}));
      // Newest first: the last one is the next to play
      next = page.items.filter((call) => call.id && call.audioAvailable && call.state !== 'ACTIVE' &&
        !doNotMonitor(call) &&
        (call.startMs > follow.lastStartMs || (call.startMs === follow.lastStartMs && call.id > follow.lastId)) &&
        !follow.played.has(call.callKey) && !channel.followQueue.some((item) => item.callKey === call.callKey))
        .pop() || null;
    } catch (e) {
      toast(e.message, true);
    }
    follow.fetching = false;
    if (channel.follow !== follow || !channel.isIdle()) {
      return;
    }
    if (next) {
      playRecording(keyOf(next), channel, state.rows.has(keyOf(next)) ? state.rows.get(keyOf(next)).call : next);
    } else {
      follow.catchUp = false;
      pump();
    }
  }

  // Above the list: what each channel follows, with a button to stop
  function showFollows() {
    const following = activeChannels().filter((channel) => channel.follow);
    followBanner.hidden = !following.length;
    followBanner.replaceChildren(...following.map((channel) => el('div', {class: 'follow-line'},
      el('span', {}, el('strong', {text: channelLabel(channel)}), ' channel follows ',
        el('strong', {text: identifier(channel.follow.to)}),
        channel.follow.system ? ' on ' + channel.follow.system : '',
        ' — it plays only this talkgroup’s calls, in order.'),
      el('button', {type: 'button', class: 'secondary', text: 'Stop following',
        onclick: () => unfollow(channel)}))));
  }

  applyStereo();
  loadPage(0);
  const unlockEvents = ['pointerdown', 'keydown', 'touchend', 'click'];
  unlockEvents.forEach((type) => document.addEventListener(type, unlockAudio, true));
  const pageShown = () => {
    if (document.visibilityState === 'visible') {
      unlockAudio();
    }
  };
  document.addEventListener('visibilitychange', pageShown);
  audioContext.addEventListener('statechange', () => {
    showAudioNotice();
    if (audioRunning()) {
      pump();
    }
  });
  const stopStatus = live.onStatus(connectionChanged);
  if (playback.autoplay) {
    updateAudioSubscription();
  }
  showQueue();
  showAudioNotice();
  // Elapsed times and level meters
  const ticker = setInterval(() => channels.forEach((channel) => channel.tick()), 100);
  // Old calls are deleted by the age-off, so the count is also read again each minute
  const countRefresh = setInterval(loadCount, 60000);

  // Unmount
  showOptionsButton();

  return () => {
    phone.removeEventListener('change', phoneChanged);
    clearInterval(countRefresh);
    clearTimeout(countTimer);
    countRequest++;
    stopPlayback();
    if (playback.audioSub) {
      playback.audioSub.close();
    }
    for (const entry of playback.followSubs.values()) {
      if (entry.handle) {
        entry.handle.close();
      } else {
        entry.closed = true;
      }
    }
    playback.followSubs.clear();
    if (state.subscription) {
      state.subscription.close();
    }
    clearInterval(ticker);
    unlockEvents.forEach((type) => document.removeEventListener(type, unlockAudio, true));
    document.removeEventListener('visibilitychange', pageShown);
    stopStatus();
    clearTimeout(playback.staleTimer);
    player.close();
    columnEditor.close();
  };
}

function localInput(iso) {
  if (!iso) {
    return '';
  }
  const date = new Date(iso);
  return new Date(date.getTime() - date.getTimezoneOffset() * 60000).toISOString().slice(0, 16);
}
