// Channels: the active playlist's channels with an editor for a channel's name, system, site, alias list, start-up,
// source frequencies, decoder and its options, auxiliary decoders, event logs and recordings, and Start/Stop.
// Viewing needs playlist.read, changes playlist.write, Start/Stop channel.control.  The decoder options come from the
// server's description of each decoder (GET /decoders), so the editor follows the decoders without a list here;
// options that aren't simple values are edited as JSON.
import {api, apiVersioned, query} from '../api.js';
import {live} from '../live.js';
import {el, prefs} from '../format.js';

const PAGE_SIZES = [25, 50, 100, 250, 500];
const EVENT_LOGS = [['CALL_EVENT', 'Call events'], ['DECODED_MESSAGE', 'Decoded messages'],
  ['TRAFFIC_CALL_EVENT', 'Traffic channel call events'],
  ['TRAFFIC_DECODED_MESSAGE', 'Traffic channel decoded messages'],
  ['BINARY_MESSAGE', 'Binary messages']];
const RECORDERS = [['BASEBAND', 'Baseband I/Q'], ['DEMODULATED_BIT_STREAM', 'Demodulated bitstream (.bits)'],
  ['MBE_CALL_SEQUENCE', 'MBE audio codec frames (.mbe)'], ['TRAFFIC_BASEBAND', 'Traffic channel baseband I/Q'],
  ['TRAFFIC_DEMODULATED_BIT_STREAM', 'Traffic channel demodulated bitstream'],
  ['TRAFFIC_MBE_CALL_SEQUENCE', 'Traffic channel MBE audio codec frames']];
const BASEBAND_RECORD_MODES = [['AUTOMATIC', 'Automatic'], ['CONTINUOUS', 'Continuous'],
  ['MANUAL', 'Manual Threshold']];
// Event logs and recordings each decoder offers, as in the desktop channel editors.  A channel keeps any others it
// already has.
const TRUNKED_LOGS = ['CALL_EVENT', 'DECODED_MESSAGE', 'TRAFFIC_CALL_EVENT', 'TRAFFIC_DECODED_MESSAGE'];
const BASIC_LOGS = ['CALL_EVENT', 'DECODED_MESSAGE'];
const ALL_RECORDERS = RECORDERS.map(([value]) => value);
const DECODER_OPTIONS = {
  AM: {logs: BASIC_LOGS, recorders: ['BASEBAND']},
  APRS: {logs: BASIC_LOGS, recorders: ['BASEBAND', 'DEMODULATED_BIT_STREAM']},
  DGPS: {logs: BASIC_LOGS, recorders: ['BASEBAND']},
  NBFM: {logs: BASIC_LOGS, recorders: ['BASEBAND'], aux: true},
  LTR: {logs: BASIC_LOGS, recorders: ['BASEBAND'], aux: true},
  LTR_NET: {logs: BASIC_LOGS, recorders: ['BASEBAND'], aux: true},
  PASSPORT: {logs: BASIC_LOGS, recorders: ['BASEBAND'], aux: true},
  DMR: {logs: TRUNKED_LOGS, recorders: ALL_RECORDERS},
  DPMR: {logs: BASIC_LOGS, recorders: ['BASEBAND', 'DEMODULATED_BIT_STREAM', 'MBE_CALL_SEQUENCE']},
  DSTAR: {logs: BASIC_LOGS, recorders: ['BASEBAND', 'DEMODULATED_BIT_STREAM', 'MBE_CALL_SEQUENCE']},
  M17: {logs: BASIC_LOGS, recorders: ['BASEBAND', 'DEMODULATED_BIT_STREAM']},
  NXDN: {logs: TRUNKED_LOGS, recorders: ALL_RECORDERS},
  OPENSKY: {logs: BASIC_LOGS, recorders: ['BASEBAND', 'DEMODULATED_BIT_STREAM']},
  P25_HVD: {logs: BASIC_LOGS, recorders: ['BASEBAND', 'DEMODULATED_BIT_STREAM']},
  P25_PHASE1: {logs: TRUNKED_LOGS, recorders: ALL_RECORDERS},
  P25_PHASE2: {logs: BASIC_LOGS, recorders: ALL_RECORDERS},
  EDACS: {logs: TRUNKED_LOGS, recorders: ['BASEBAND', 'DEMODULATED_BIT_STREAM', 'TRAFFIC_BASEBAND',
    'TRAFFIC_DEMODULATED_BIT_STREAM', 'TRAFFIC_MBE_CALL_SEQUENCE']},
  MPT1327: {logs: TRUNKED_LOGS, recorders: ['BASEBAND', 'DEMODULATED_BIT_STREAM', 'TRAFFIC_BASEBAND',
    'TRAFFIC_DEMODULATED_BIT_STREAM']},
  MOTOROLA_TYPE_II: {logs: TRUNKED_LOGS, recorders: ['BASEBAND', 'DEMODULATED_BIT_STREAM', 'TRAFFIC_BASEBAND']},
  TETRA: {logs: BASIC_LOGS, recorders: ['BASEBAND', 'DEMODULATED_BIT_STREAM']},
  TETRAPOL: {logs: BASIC_LOGS, recorders: ['BASEBAND', 'DEMODULATED_BIT_STREAM']},
  YSF: {logs: BASIC_LOGS, recorders: ['BASEBAND', 'DEMODULATED_BIT_STREAM', 'MBE_CALL_SEQUENCE']}
};
// Decoder option labels and hints where the field name alone isn't clear
const FIELD_LABELS = {
  traffic_channel_pool_size: ['Traffic channel pool size', 'Most traffic channels decoded at once'],
  ignore_data_calls: ['Ignore data calls'],
  ignore_encrypted_calls: ['Ignore encrypted calls'],
  ignore_crc: ['Ignore CRC checksums'],
  use_compressed_talkgroups: ['Use compressed talkgroups'],
  color_code_filter: ['Color code filter'],
  nac_access_filter: ['NAC filter'],
  ran_filter: ['RAN filter'],
  timeslot: ['Timeslot map', 'Logical channel numbers and their frequencies, as JSON'],
  channelMap: ['Channel map', 'Channel numbers and their frequencies, as JSON'],
  channelMapName: ['Channel map', 'Name of a channel map (see Channel Maps in the API)'],
  call_timeout: ['Call timeout (seconds)'],
  squelch: ['Squelch threshold (dB)'],
  autoTrack: ['Squelch auto-track'],
  talkgroup: ['Channel talkgroup', 'Talkgroup that calls on this channel are given'],
  audioALC: ['Audio level control (ALC)'],
  audioFilter: ['Audio filter'],
  ctcssFineResolution: ['CTCSS fine resolution'],
  squelchDecoder: ['Squelch tones (CTCSS/DCS)', 'As JSON'],
  squelchNoiseOpenThreshold: ['Squelch noise open threshold'],
  squelchNoiseCloseThreshold: ['Squelch noise close threshold'],
  squelchHysteresisOpenThreshold: ['Squelch hysteresis open'],
  squelchHysteresisCloseThreshold: ['Squelch hysteresis close'],
  scramble_parameters: ['Scramble parameters', 'WACN, system and NAC as JSON, or null'],
  auto_detect_scramble_parameters: ['Detect scramble parameters'],
  provoice_voice_marker: ['ProVoice voice marker'],
  esk: ['ESK (extended system key)'],
  lcnFrequencies: ['LCN frequencies', 'Frequencies in Hz, comma separated, in LCN order'],
  voiceMode: ['Voice mode'],
  bandplan_type: ['Band plan'],
  obt_base_frequency: ['OBT base frequency (MHz)'],
  obt_spacing: ['OBT channel spacing (MHz)'],
  obt_offset: ['OBT channel offset'],
  analog_deemphasis: ['Analog de-emphasis'],
  speechCodec: ['Speech codec'],
  charset: ['Character set']
};
const SOURCE_TUNER = 'sourceConfigTuner';
const SOURCE_MULTIPLE = 'sourceConfigTunerMultipleFrequency';

function humanize(name) {
  const words = name.replace(/_/g, ' ').replace(/([a-z])([A-Z])/g, '$1 $2').toLowerCase();
  return words.charAt(0).toUpperCase() + words.slice(1);
}

function megahertz(hz) {
  return hz ? (hz / 1e6).toFixed(6).replace(/0{1,2}$/, '') : '';
}

// Hz from MHz text.  Throws with the reason when the text isn't a frequency.
function parseMegahertz(text) {
  const value = Number(text.trim());
  if (!text.trim() || !Number.isFinite(value) || value <= 0) {
    throw new Error('must be a frequency in MHz, for example 851.0125');
  }
  return Math.round(value * 1e6);
}

// A JSON value with an access code filter's fields (NAC, color code, RAN)
function isAccessFilter(value) {
  return !!value && typeof value === 'object' && !Array.isArray(value) && 'enabled' in value && 'mode' in value &&
    'values' in value;
}

export function mount(container, toast, me) {
  const permissions = (me && me.permissions) || [];
  const canWrite = permissions.includes('playlist.write');
  const canControl = permissions.includes('channel.control');
  const state = {
    rows: new Map(),      // channel id -> {channel, tr}: every channel; the table shows one page of them
    page: 0,
    pageSize: prefs.get('channels.pageSize', 25),
    decoders: [],         // from GET /decoders: {decoder, label, protocol, defaults, fields}
    auxDecoders: [],
    aliasLists: [],
    channelMaps: [],
    tunerNames: [],
    editing: null,        // {id, version, config}; id null for a new channel
    dirty: false,
    saving: false,
    loadRequest: 0
  };
  let disposed = false;
  const subscriptions = [];
  const refetchTimers = new Map();

  // ---- Layout ----
  const search = el('input', {type: 'search', placeholder: 'Name, system, site or decoder',
    'aria-label': 'Filter channels'});
  const runningOnly = el('input', {type: 'checkbox'});
  const countLabel = el('span', {class: 'call-count'});
  const newButton = canWrite ? el('button', {type: 'button', text: 'New channel', onclick: () => newChannel()}) :
    null;
  const tbody = el('tbody');
  const previous = el('button', {type: 'button', class: 'secondary', text: '◀ Previous',
    onclick: () => goToPage(state.page - 1)});
  const next = el('button', {type: 'button', class: 'secondary', text: 'Next ▶',
    onclick: () => goToPage(state.page + 1)});
  const pageLabel = el('span', {class: 'page-label'});
  const pageSize = el('select', {'aria-label': 'Channels per page'},
    ...PAGE_SIZES.map((size) => el('option', {value: size, text: size + ' per page',
      selected: size === state.pageSize})));
  pageSize.addEventListener('change', () => {
    const first = state.page * state.pageSize;
    state.pageSize = Number(pageSize.value);
    prefs.set('channels.pageSize', state.pageSize);
    state.page = Math.floor(first / state.pageSize);
    render();
  });
  const listPanel = el('section', {class: 'panel alias-list-panel'},
    el('h2', {text: 'Channels'}),
    el('div', {class: 'controls'}, search, el('label', {class: 'check'}, runningOnly, ' Running only'), countLabel,
      newButton),
    el('div', {class: 'pager'}, previous, pageLabel, next, pageSize),
    el('div', {class: 'table-wrap alias-table-wrap'}, el('table', {class: 'grid aliases channel-list'},
      el('colgroup', {}, el('col', {class: 'ccol-state'}), el('col', {class: 'ccol-name'}),
        el('col', {class: 'ccol-system'}), el('col', {class: 'ccol-decoder'}), el('col', {class: 'ccol-frequency'})),
      el('thead', {}, el('tr', {}, el('th', {text: ''}), el('th', {text: 'Name'}), el('th', {text: 'System / site'}),
        el('th', {text: 'Decoder'}), el('th', {class: 'num', text: 'Frequency'}))),
      tbody)));
  const editorPanel = el('section', {class: 'panel alias-editor-panel'});
  const datalists = {
    systems: el('datalist', {id: 'channel-systems'}),
    sites: el('datalist', {id: 'channel-sites'}),
    aliasLists: el('datalist', {id: 'channel-alias-lists'}),
    maps: el('datalist', {id: 'channel-maps'}),
    tuners: el('datalist', {id: 'channel-tuners'})
  };
  container.append(el('div', {class: 'aliases-layout'}, listPanel, editorPanel), ...Object.values(datalists));
  showEmptyEditor();
  search.addEventListener('input', applyFilter);
  runningOnly.addEventListener('change', applyFilter);

  // ---- Loading ----
  async function loadReferenceData() {
    const read = async (path) => {
      try {
        return (await api('GET', path)).items;
      } catch (e) {
        return [];
      }
    };
    const [decoders, auxDecoders, aliasLists, maps, tuners] = await Promise.all([read('/decoders'),
      read('/aux-decoders'), read('/alias-lists'), read('/channel-maps'), read('/tuners')]);
    state.decoders = decoders;
    state.auxDecoders = auxDecoders;
    state.aliasLists = aliasLists.map((list) => list.name);
    state.channelMaps = maps.map((map) => map.name);
    state.tunerNames = [...new Set(tuners.map((tuner) => tuner.name))];
    datalists.aliasLists.replaceChildren(...state.aliasLists.map((value) => el('option', {value})));
    datalists.maps.replaceChildren(...state.channelMaps.map((value) => el('option', {value})));
    datalists.tuners.replaceChildren(...state.tunerNames.map((value) => el('option', {value})));
  }

  async function loadChannels() {
    const request = ++state.loadRequest;
    const channels = [];
    countLabel.textContent = 'Loading…';
    try {
      let cursor = null;
      do {
        const page = await api('GET', '/channels' + query({limit: 500, cursor}));
        channels.push(...page.items);
        cursor = page.nextCursor;
      } while (cursor && request === state.loadRequest);
    } catch (e) {
      toast(e.message, true);
    }
    if (disposed || request !== state.loadRequest) {
      return;
    }
    state.rows.clear();
    channels.forEach(setRow);
    updateDatalists();
    render();
  }

  // ---- List ----
  function setRow(channel) {
    let row = state.rows.get(channel.id);
    if (!row) {
      row = {channel, tr: el('tr', {onclick: () => openChannel(row.channel.id)})};
      state.rows.set(channel.id, row);
    }
    row.channel = channel;
    fillRow(row);
  }

  function fillRow(row) {
    const channel = row.channel;
    const frequencies = (channel.source && channel.source.frequencies) || [];
    const frequency = frequencies.length ? megahertz(frequencies[0]) + (frequencies.length > 1 ?
      ' +' + (frequencies.length - 1) : '') : '';
    const where = [channel.system, channel.site].filter(Boolean).join(' / ');
    row.tr.classList.toggle('running', !!channel.processing);
    row.tr.replaceChildren(
      el('td', {class: 'state', title: channel.processing ? 'Running' : 'Stopped'}, el('span', {class: 'dot'})),
      el('td', {text: channel.name, title: channel.name + (channel.autoStart ? ' (starts automatically)' : '')}),
      el('td', {text: where, title: where}),
      el('td', {text: decoderLabel(channel.decoder), title: decoderLabel(channel.decoder)}),
      el('td', {class: 'num', text: frequency, title: frequencies.map(megahertz).join(', ')}));
  }

  function decoderLabel(decoder) {
    const known = state.decoders.find((item) => item.decoder === decoder);
    return known ? known.label : (decoder || '');
  }

  function compareRows(a, b) {
    const key = (channel) => [channel.system, channel.site, channel.name].map((value) => (value || '').toLowerCase());
    const [x, y] = [key(a), key(b)];
    for (let i = 0; i < x.length; i++) {
      const order = x[i].localeCompare(y[i], undefined, {numeric: true});
      if (order) {
        return order;
      }
    }
    return a.id - b.id;
  }

  function matches(channel) {
    if (runningOnly.checked && !channel.processing) {
      return false;
    }
    const text = search.value.trim().toLowerCase();
    return !text || [channel.name, channel.system, channel.site, decoderLabel(channel.decoder)]
      .some((value) => value && value.toLowerCase().includes(text));
  }

  function shownRows() {
    return [...state.rows.values()].filter((row) => matches(row.channel))
      .sort((a, b) => compareRows(a.channel, b.channel));
  }

  function render() {
    const rows = shownRows();
    const pages = Math.max(1, Math.ceil(rows.length / state.pageSize));
    state.page = Math.min(Math.max(0, state.page), pages - 1);
    const start = state.page * state.pageSize;
    tbody.replaceChildren(...rows.slice(start, start + state.pageSize).map((row) => row.tr));
    pageLabel.textContent = 'Page ' + (state.page + 1) + ' of ' + pages;
    previous.disabled = state.page === 0;
    next.disabled = state.page >= pages - 1;
    const running = [...state.rows.values()].filter((row) => row.channel.processing).length;
    countLabel.textContent = (rows.length === state.rows.size ? state.rows.size : rows.length + ' of ' +
      state.rows.size) + ' channels, ' + running + ' running';
    markSelected();
  }

  function goToPage(page) {
    state.page = page;
    render();
    tbody.closest('.table-wrap').scrollTop = 0;
  }

  function showChannelPage(id) {
    const index = shownRows().findIndex((row) => row.channel.id === id);
    if (index >= 0) {
      state.page = Math.floor(index / state.pageSize);
      render();
    }
  }

  function applyFilter() {
    state.page = 0;
    render();
  }

  function markSelected() {
    for (const [id, row] of state.rows) {
      row.tr.classList.toggle('selected', !!state.editing && state.editing.id === id);
    }
  }

  function updateDatalists() {
    const systems = new Set();
    const sites = new Set();
    for (const {channel} of state.rows.values()) {
      if (channel.system) {
        systems.add(channel.system);
      }
      if (channel.site) {
        sites.add(channel.site);
      }
    }
    datalists.systems.replaceChildren(...[...systems].sort().map((value) => el('option', {value})));
    datalists.sites.replaceChildren(...[...sites].sort().map((value) => el('option', {value})));
  }

  // Reads the channel's list entry again, for example after it starts or stops
  function refetchRow(id, delay = 300) {
    clearTimeout(refetchTimers.get(id));
    refetchTimers.set(id, setTimeout(async () => {
      refetchTimers.delete(id);
      try {
        const channel = await api('GET', '/channels/' + id);
        if (!disposed) {
          setRow(channel);
          render();
          updateRunState();
        }
      } catch (e) {
        if (e.status === 404) {
          removeRow(id);
        }
      }
    }, delay));
  }

  function removeRow(id) {
    if (state.rows.delete(id)) {
      render();
    }
  }

  // ---- Opening and creating ----
  function confirmDiscard() {
    return !state.dirty || confirm('Discard the unsaved changes to ' + (state.editing && state.editing.config.name ?
      state.editing.config.name : 'this channel') + '?');
  }

  async function openChannel(id) {
    if (state.editing && state.editing.id === id) {
      return;
    }
    if (!confirmDiscard()) {
      return;
    }
    try {
      const {data, version} = await apiVersioned('GET', '/channels/' + id + '/configuration');
      if (!disposed) {
        showEditor(data, version);
      }
    } catch (e) {
      toast(e.message, true);
    }
  }

  function newChannel(copyOf = null) {
    if (!confirmDiscard()) {
      return;
    }
    const decoder = state.decoders.find((item) => item.decoder === 'P25_PHASE1') || state.decoders[0];
    const config = copyOf ? Object.assign(structuredClone(copyOf), {id: null, name: copyOf.name + ' (copy)',
      autoStart: false, autoStartOrder: null}) : {
      id: null, name: '', system: null, site: null, aliasList: state.aliasLists[0] || null, autoStart: false,
      autoStartOrder: null, autoAddTalkerAliases: false,
      source: {type: SOURCE_TUNER, frequency: 0, preferred_tuner: null, source_type: 'TUNER'},
      decode: decoder ? structuredClone(decoder.defaults) : null,
      auxDecode: {aux_decoder: []}, eventLog: {logger: []},
      record: {recorder: [], baseband_record_mode: 'AUTOMATIC'}
    };
    showEditor(config, null);
    if (copyOf) {
      setDirty(true);
    }
    editorPanel.querySelector('input[name=name]').focus();
  }

  function showEmptyEditor() {
    state.editing = null;
    state.editor = null;
    setDirty(false);
    markSelected();
    editorPanel.replaceChildren(el('p', {class: 'note', text: canWrite ?
      'Choose a channel to see or change it, or create a new one.' : 'Choose a channel to see it.'}));
  }

  // ---- Editor ----
  function showEditor(config, version) {
    state.editing = {id: config.id ?? null, version, config};
    markSelected();
    const input = (name, attributes = {}) => el('input', Object.assign({name, disabled: !canWrite}, attributes));
    const field = (label, control, hint) => el('label', {class: 'alias-field'}, el('span', {text: label}), control,
      hint ? el('small', {class: 'note', text: hint}) : null);

    // General
    const name = input('name', {value: config.name || '', required: true});
    const system = input('system', {value: config.system || '', list: 'channel-systems'});
    const site = input('site', {value: config.site || '', list: 'channel-sites'});
    const aliasList = input('aliasList', {value: config.aliasList || '', list: 'channel-alias-lists'});
    const autoStart = input('autoStart', {type: 'checkbox', checked: !!config.autoStart});
    const autoStartOrder = input('autoStartOrder', {type: 'number', min: 0, class: 'short',
      value: config.autoStartOrder ?? '', placeholder: 'Order', 'aria-label': 'Start order'});
    const talkerAliases = input('autoAddTalkerAliases', {type: 'checkbox', checked: !!config.autoAddTalkerAliases});

    // Source
    const sourceSection = el('div');
    let source = structuredClone(config.source || {type: SOURCE_TUNER, frequency: 0});
    const renderSource = () => sourceSection.replaceChildren(sourceEditor(source, (next) => {
      source = next;
      renderSource();
      setDirty(true);
    }));
    renderSource();

    // Decoder
    const decoderSection = el('div');
    let decode = structuredClone(config.decode || {});
    let decodeEditor = null;
    const decoderSelect = el('select', {name: 'decoder', disabled: !canWrite, 'aria-label': 'Decoder'},
      ...state.decoders.map((item) => el('option', {value: item.decoder, text: item.label,
        selected: item.defaults.type === decode.type})));
    if (!state.decoders.some((item) => item.defaults.type === decode.type)) {
      decoderSelect.prepend(el('option', {value: '', text: decode.type || 'None', selected: true}));
    }
    const renderDecoder = () => {
      decodeEditor = decoderEditor(decode);
      decoderSection.replaceChildren(decodeEditor.element);
      renderOutputs();
    };
    decoderSelect.addEventListener('change', () => {
      const chosen = state.decoders.find((item) => item.decoder === decoderSelect.value);
      if (chosen) {
        decode = structuredClone(chosen.defaults);
        renderDecoder();
      }
    });

    // Aux decoders, event logs and recordings: the choices depend on the decoder
    const outputs = el('div');
    const aux = new Set(((config.auxDecode || {}).aux_decoder) || []);
    const logs = new Set(((config.eventLog || {}).logger) || []);
    const recorders = new Set(((config.record || {}).recorder) || []);
    const initialMode = config.record?.baseband_record_mode ||
      (config.record?.baseband_squelch_db != null ? 'MANUAL' : 'CONTINUOUS');
    const modeSelect = el('select', {disabled: !canWrite || !recorders.has('BASEBAND'),
      'aria-label': 'Baseband recording mode'},
      ...BASEBAND_RECORD_MODES.map(([value, label]) => el('option', {value, text: label,
        selected: value === initialMode})));
    const squelch = el('input', {type: 'number', min: -110, max: 0, step: 1, placeholder: '-110 to 0',
      value: config.record?.baseband_squelch_db ?? '', disabled: !canWrite || !recorders.has('BASEBAND'),
      oninput: () => markInvalid(squelch,
        squelch.value === '' || squelch.validity.valid ? null : 'Enter a whole number from -110 to 0 dB')});
    const squelchControl = el('label', {class: 'check', hidden: initialMode !== 'MANUAL'},
      'Threshold (dB) ', squelch);
    const updateBasebandControls = () => {
      const enabled = recorders.has('BASEBAND');
      modeSelect.disabled = !canWrite || !enabled;
      squelch.disabled = !canWrite || !enabled;
      squelchControl.hidden = modeSelect.value !== 'MANUAL';
      if (!enabled || modeSelect.value !== 'MANUAL') {
        if (!squelch.validity.valid) {
          squelch.value = '';
        }
        markInvalid(squelch, null);
      }
    };
    modeSelect.addEventListener('change', updateBasebandControls);
    const checkList = (values, chosen) => el('div', {class: 'check-list'}, ...values.flatMap(([value, label]) => {
      const checkbox = el('input', {type: 'checkbox', disabled: !canWrite, checked: chosen.has(value),
        onchange: () => {
          if (checkbox.checked) {
            chosen.add(value);
          } else {
            chosen.delete(value);
          }
          if (value === 'BASEBAND') {
            updateBasebandControls();
          }
        }});
      const control = el('label', {class: 'check'}, checkbox, ' ' + label);
      return value === 'BASEBAND' ? [control, modeSelect, squelchControl] : [control];
    }));
    function renderOutputs() {
      const decoder = state.decoders.find((item) => item.defaults.type === decode.type);
      const options = (decoder && DECODER_OPTIONS[decoder.decoder]) || {logs: BASIC_LOGS, recorders: ['BASEBAND']};
      const offered = (all, allowed, chosen) => all.filter(([value]) => allowed.includes(value) || chosen.has(value));
      outputs.replaceChildren(
        options.aux || aux.size ? el('h3', {text: 'Auxiliary decoders'}) : null,
        options.aux || aux.size ? checkList(state.auxDecoders.map((item) => [item.decoder, item.label]), aux) : null,
        el('h3', {text: 'Event logs'}),
        checkList(offered(EVENT_LOGS, options.logs, logs), logs),
        el('h3', {text: 'Recordings'}),
        checkList(offered(RECORDERS, options.recorders, recorders), recorders));
    }
    renderDecoder();

    // Buttons, run state and banners
    const banner = el('div', {class: 'editor-banner', hidden: true});
    const dirtyNote = el('span', {class: 'note dirty-note'});
    const saveButton = el('button', {type: 'submit', text: config.id == null ? 'Create' : 'Save'});
    const runState = el('span', {class: 'run-state'});
    const runButton = canControl && config.id != null ? el('button', {type: 'button', class: 'secondary',
      onclick: () => startStop()}) : null;
    const buttons = el('div', {class: 'editor-buttons'},
      canWrite ? saveButton : null,
      canWrite ? el('button', {type: 'button', class: 'secondary', text: config.id == null ? 'Cancel' : 'Revert',
        onclick: () => revert()}) : null,
      canWrite && config.id != null ? el('button', {type: 'button', class: 'secondary', text: 'Duplicate',
        onclick: () => newChannel(currentConfig(false) || config)}) : null,
      canWrite && config.id != null ? el('button', {type: 'button', class: 'secondary danger', text: 'Delete',
        onclick: () => deleteChannel()}) : null,
      dirtyNote,
      canWrite ? null : el('span', {class: 'note', text: 'Read only: changing channels needs playlist.write.'}));

    const form = el('form', {class: 'alias-form', novalidate: true},
      el('div', {class: 'editor-title'}, el('h2', {text: config.id == null ? 'New channel' : config.name}),
        runState, runButton),
      banner,
      el('div', {class: 'alias-grid'},
        field('Name', name),
        field('Alias list', aliasList, 'Aliases that name this channel’s talkgroups and radios'),
        field('System', system), field('Site', site)),
      el('div', {class: 'check-list'},
        el('label', {class: 'check'}, autoStart, ' Start automatically'), autoStartOrder,
        el('label', {class: 'check'}, talkerAliases, ' Add talker aliases to the alias list automatically')),
      el('h3', {text: 'Source'}),
      sourceSection,
      el('h3', {text: 'Decoder'}),
      el('div', {class: 'alias-grid'}, field('Decoder', decoderSelect,
        'Changing the decoder starts from its default options')),
      decoderSection,
      outputs,
      buttons);
    form.addEventListener('input', () => setDirty(true));
    form.addEventListener('change', () => setDirty(true));
    form.addEventListener('submit', (event) => {
      event.preventDefault();
      save();
    });
    editorPanel.replaceChildren(form);
    state.editor = {form, banner, dirtyNote, saveButton, runState, runButton};
    setDirty(false);
    updateRunState();

    function currentConfig(report = true) {
      const fail = (control, message) => {
        if (report) {
          markInvalid(control, message);
          control.focus();
          toast(message, true);
        }
        return null;
      };
      if (!name.value.trim()) {
        return fail(name, 'The channel needs a name');
      }
      const invalid = form.querySelector('.invalid');
      if (invalid) {
        return fail(invalid, 'Fix the highlighted fields: ' + (invalid.title || 'not valid'));
      }
      const order = autoStartOrder.value.trim();
      const record = Object.assign({}, config.record, {recorder: [...recorders],
        baseband_record_mode: modeSelect.value});
      if (modeSelect.value === 'MANUAL') {
        if (recorders.has('BASEBAND') && (squelch.value === '' || !squelch.validity.valid)) {
          return fail(squelch, 'Enter a whole number from -110 to 0 dB');
        }
        if (squelch.value === '') {
          delete record.baseband_squelch_db;
        } else {
          record.baseband_squelch_db = Number(squelch.value);
        }
      } else {
        delete record.baseband_squelch_db;
      }
      return {
        id: config.id ?? null, name: name.value.trim(), system: system.value.trim() || null,
        site: site.value.trim() || null, aliasList: aliasList.value.trim() || null, autoStart: autoStart.checked,
        autoStartOrder: order ? Number(order) : null, autoAddTalkerAliases: talkerAliases.checked,
        source, decode: decodeEditor.value(),
        auxDecode: Object.assign({}, config.auxDecode, {aux_decoder: [...aux]}),
        eventLog: Object.assign({}, config.eventLog, {logger: [...logs]}),
        record
      };
    }
    state.editor.currentConfig = currentConfig;
  }

  function markInvalid(control, message) {
    control.classList.toggle('invalid', !!message);
    control.title = message || '';
  }

  // Source: one frequency or several (rotated through until one decodes), and an optional preferred tuner.  Other
  // source types are edited as JSON.
  function sourceEditor(source, replace) {
    const wrapper = el('div');
    const known = source.type === SOURCE_TUNER || source.type === SOURCE_MULTIPLE;
    const typeSelect = el('select', {disabled: !canWrite, 'aria-label': 'Source'},
      el('option', {value: SOURCE_TUNER, text: 'Tuner: one frequency', selected: source.type === SOURCE_TUNER}),
      el('option', {value: SOURCE_MULTIPLE, text: 'Tuner: several frequencies, tried in turn',
        selected: source.type === SOURCE_MULTIPLE}),
      known ? null : el('option', {value: '', text: source.type || 'Other', selected: true}));
    typeSelect.addEventListener('change', () => {
      const frequencies = source.type === SOURCE_MULTIPLE ? (source.frequency || []) :
        (source.frequency ? [source.frequency] : []);
      if (typeSelect.value === SOURCE_TUNER) {
        replace({type: SOURCE_TUNER, frequency: frequencies[0] || 0, preferred_tuner: source.preferred_tuner ?? null,
          source_type: 'TUNER'});
      } else if (typeSelect.value === SOURCE_MULTIPLE) {
        replace({type: SOURCE_MULTIPLE, frequency: frequencies, preferred_tuner: source.preferred_tuner ?? null,
          frequency_rotation_delay: source.frequency_rotation_delay || 1000,
          source_type: 'TUNER_MULTIPLE_FREQUENCIES'});
      }
    });
    wrapper.append(el('div', {class: 'alias-grid'}, el('label', {class: 'alias-field'}, el('span', {text: 'Source'}),
      typeSelect)));
    if (!known) {
      wrapper.append(jsonBox(source, (value) => {
        Object.keys(source).forEach((key) => delete source[key]);
        Object.assign(source, value);
      }, 'Source as JSON'));
      return wrapper;
    }

    const frequencies = source.type === SOURCE_MULTIPLE ? source.frequency || (source.frequency = []) : null;
    const frequencyRow = (value, index) => {
      const box = el('input', {class: 'medium', disabled: !canWrite, value: megahertz(value), placeholder: 'MHz',
        'aria-label': 'Frequency in MHz', inputmode: 'decimal'});
      box.addEventListener('input', () => {
        try {
          const hz = parseMegahertz(box.value);
          if (frequencies) {
            frequencies[index] = hz;
          } else {
            source.frequency = hz;
          }
          markInvalid(box, null);
        } catch (e) {
          markInvalid(box, 'Frequency ' + e.message);
        }
      });
      if (!value) {
        markInvalid(box, 'Frequency must be a frequency in MHz, for example 851.0125');
      }
      return el('div', {class: 'id-row'}, el('span', {class: 'id-type', text: frequencies ?
        'Frequency ' + (index + 1) : 'Frequency'}), box, el('span', {class: 'note', text: 'MHz'}),
      frequencies && canWrite ? el('button', {type: 'button', class: 'secondary remove', text: '✕',
        title: 'Remove', 'aria-label': 'Remove', onclick: () => {
          frequencies.splice(index, 1);
          replace(source);
        }}) : null);
    };
    const rows = el('div', {class: 'id-rows'}, ...(frequencies ? frequencies.map(frequencyRow) :
      [frequencyRow(source.frequency, 0)]));
    wrapper.append(rows);
    if (frequencies && canWrite) {
      wrapper.append(el('button', {type: 'button', class: 'secondary', text: 'Add frequency', onclick: () => {
        frequencies.push(0);
        replace(source);
      }}));
    }
    const preferred = el('input', {disabled: !canWrite, list: 'channel-tuners', value: source.preferred_tuner || '',
      placeholder: 'Any tuner'});
    preferred.addEventListener('input', () => {
      source.preferred_tuner = preferred.value.trim() || null;
    });
    const fields = [el('label', {class: 'alias-field'}, el('span', {text: 'Preferred tuner'}), preferred,
      el('small', {class: 'note', text: 'Used first when it can tune the frequency'}))];
    if (frequencies) {
      const delay = el('input', {type: 'number', min: 100, class: 'short', disabled: !canWrite,
        value: source.frequency_rotation_delay ?? 1000});
      delay.addEventListener('input', () => {
        const value = Number(delay.value);
        markInvalid(delay, Number.isInteger(value) && value >= 100 ? null : 'Delay must be at least 100 ms');
        source.frequency_rotation_delay = value;
      });
      fields.push(el('label', {class: 'alias-field'}, el('span', {text: 'Try the next frequency after (ms)'}), delay));
    }
    wrapper.append(el('div', {class: 'alias-grid source-options'}, ...fields));
    return wrapper;
  }

  // The decoder's options from the server's description of its fields
  function decoderEditor(decode) {
    const decoder = state.decoders.find((item) => item.defaults.type === decode.type);
    const element = el('div', {class: 'alias-grid decoder-options'});
    if (!decoder) {
      element.append(jsonBox(decode, (value) => {
        Object.keys(decode).forEach((key) => delete decode[key]);
        Object.assign(decode, value);
      }, 'Decoder configuration as JSON'));
      return {element, value: () => decode};
    }
    if (!decoder.fields.length) {
      element.append(el('p', {class: 'note', text: 'This decoder has no options.'}));
    }
    for (const option of decoder.fields) {
      const [label, hint] = FIELD_LABELS[option.name] || [humanize(option.name)];
      const value = decode[option.name];
      let control;
      if (option.kind === 'boolean') {
        control = el('input', {type: 'checkbox', disabled: !canWrite, checked: !!value});
        control.addEventListener('change', () => {
          decode[option.name] = control.checked;
        });
        element.append(el('label', {class: 'check alias-check', title: hint || ''}, control, ' ' + label));
        continue;
      }
      if (option.kind === 'enum' && option.choices) {
        control = el('select', {disabled: !canWrite},
          ...option.choices.map((choice) => el('option', {value: choice.value, text: choice.label,
            selected: choice.value === value})));
        control.addEventListener('change', () => {
          decode[option.name] = control.value;
        });
      } else if (option.kind === 'integer' || option.kind === 'number') {
        control = el('input', {type: 'number', disabled: !canWrite, value: value ?? '',
          step: option.kind === 'integer' ? '1' : 'any'});
        control.addEventListener('input', () => {
          const parsed = Number(control.value);
          const valid = control.value.trim() !== '' && Number.isFinite(parsed) &&
            (option.kind !== 'integer' || Number.isInteger(parsed));
          markInvalid(control, valid ? null : label + ' must be ' + (option.kind === 'integer' ? 'a whole number' :
            'a number'));
          decode[option.name] = parsed;
        });
      } else if (option.kind === 'string') {
        control = el('input', {disabled: !canWrite, value: value ?? '',
          list: option.name === 'channelMapName' ? 'channel-maps' : null});
        control.addEventListener('input', () => {
          decode[option.name] = control.value.trim() || null;
        });
      } else if (isAccessFilter(value)) {
        element.append(accessFilter(label, value));
        continue;
      } else {
        element.append(el('div', {class: 'alias-field wide-field'}, el('span', {text: label}),
          jsonBox(value, (parsed) => {
            decode[option.name] = parsed;
          }, label + ' as JSON', true), hint ? el('small', {class: 'note', text: hint}) : null));
        continue;
      }
      element.append(el('label', {class: 'alias-field'}, el('span', {text: label}), control,
        hint ? el('small', {class: 'note', text: hint}) : null));
    }
    return {element, value: () => decode};
  }

  // NAC, color code or RAN filter: on or off, include or exclude, and the values
  function accessFilter(label, filter) {
    const enabled = el('input', {type: 'checkbox', disabled: !canWrite, checked: !!filter.enabled});
    const mode = el('select', {disabled: !canWrite}, el('option', {value: 'INCLUDE', text: 'Only these',
      selected: filter.mode === 'INCLUDE'}), el('option', {value: 'EXCLUDE', text: 'All but these',
      selected: filter.mode === 'EXCLUDE'}));
    const format = el('select', {disabled: !canWrite}, el('option', {value: 'DECIMAL', text: 'Decimal',
      selected: filter.format === 'DECIMAL'}), el('option', {value: 'HEX', text: 'Hexadecimal',
      selected: filter.format === 'HEX'}));
    const values = el('input', {class: 'wide', disabled: !canWrite, value: filter.values || '',
      placeholder: 'Values, comma separated'});
    enabled.addEventListener('change', () => {
      filter.enabled = enabled.checked;
    });
    mode.addEventListener('change', () => {
      filter.mode = mode.value;
    });
    format.addEventListener('change', () => {
      filter.format = format.value;
    });
    values.addEventListener('input', () => {
      filter.values = values.value.trim();
    });
    return el('div', {class: 'alias-field wide-field'}, el('span', {text: label}),
      el('div', {class: 'id-row'}, el('label', {class: 'check'}, enabled, ' On'), mode, format, values));
  }

  // A JSON value in a text box; set receives the parsed value
  function jsonBox(value, set, label, allowNull = false) {
    const area = el('textarea', {class: 'json', rows: '3', spellcheck: 'false', disabled: !canWrite,
      'aria-label': label});
    area.value = JSON.stringify(value ?? null, null, 1);
    area.addEventListener('input', () => {
      try {
        const parsed = JSON.parse(area.value);
        if (parsed === null && !allowNull) {
          throw new Error('needs a value');
        }
        set(parsed);
        markInvalid(area, null);
      } catch (e) {
        markInvalid(area, label + ' isn’t valid JSON: ' + e.message);
      }
    });
    return area;
  }

  function setDirty(dirty) {
    state.dirty = dirty && canWrite;
    if (state.editor && state.editing) {
      state.editor.dirtyNote.textContent = state.dirty ? 'Unsaved changes' : '';
      state.editor.saveButton.disabled = !state.dirty && state.editing.id != null;
    }
  }

  // Running or stopped, from the channel's list entry
  function updateRunState() {
    if (!state.editor || !state.editing || state.editing.id == null) {
      return;
    }
    const row = state.rows.get(state.editing.id);
    const running = !!(row && row.channel.processing);
    state.editor.runState.textContent = running ? 'Running' : 'Stopped';
    state.editor.runState.classList.toggle('running', running);
    if (state.editor.runButton) {
      state.editor.runButton.textContent = running ? 'Stop' : 'Start';
      state.editor.runButton.disabled = false;
    }
  }

  async function startStop() {
    const id = state.editing.id;
    const row = state.rows.get(id);
    const running = !!(row && row.channel.processing);
    state.editor.runButton.disabled = true;
    try {
      await api('POST', '/channels/' + id + (running ? '/stop' : '/start'));
    } catch (e) {
      toast(e.message, true);
    }
    refetchRow(id, 0);
  }

  function showBanner(text, actionText, action) {
    const banner = state.editor && state.editor.banner;
    if (!banner) {
      return;
    }
    banner.replaceChildren(el('span', {text}),
      actionText ? el('button', {type: 'button', class: 'secondary', text: actionText, onclick: action}) : null);
    banner.hidden = false;
  }

  async function reloadEditing() {
    const id = state.editing && state.editing.id;
    if (id == null) {
      return;
    }
    try {
      const {data, version} = await apiVersioned('GET', '/channels/' + id + '/configuration');
      showEditor(data, version);
    } catch (e) {
      if (e.status === 404) {
        showEmptyEditor();
        toast('The channel was deleted');
      } else {
        toast(e.message, true);
      }
    }
  }

  function revert() {
    if (!confirmDiscard()) {
      return;
    }
    if (state.editing.id == null) {
      showEmptyEditor();
    } else {
      setDirty(false);
      reloadEditing();
    }
  }

  async function save() {
    const config = state.editor.currentConfig();
    if (!config || state.saving) {
      return;
    }
    state.saving = true;
    state.editor.saveButton.disabled = true;
    try {
      const creating = state.editing.id == null;
      // An update returns the configuration and whether the running channel needs a restart to use it
      const response = creating ? await apiVersioned('POST', '/channels', config) :
        await apiVersioned('PUT', '/channels/' + state.editing.id + '/configuration', config, state.editing.version);
      const data = creating ? response.data : response.data.configuration;
      showEditor(data, response.version);
      refetchRow(data.id, 0);
      toast(creating ? 'Created ' + data.name : 'Saved ' + data.name);
      if (!creating && response.data.restartRequired) {
        showBanner('Saved.  The channel keeps running with its previous configuration until it restarts.',
          canControl ? 'Restart now' : null, () => restart(data.id));
      }
    } catch (e) {
      if (e.status === 412) {
        showBanner('This channel was changed elsewhere since you opened it, so your changes weren’t saved.  ' +
          'Reload to see the current channel (your changes are lost).', 'Reload', () => {
          setDirty(false);
          reloadEditing();
        });
      } else {
        toast(e.message, true);
      }
      setDirty(true);
    } finally {
      state.saving = false;
    }
  }

  async function restart(id) {
    try {
      await api('POST', '/channels/' + id + '/stop');
      await api('POST', '/channels/' + id + '/start');
      state.editor.banner.hidden = true;
      toast('Restarted');
    } catch (e) {
      toast(e.message, true);
    }
    refetchRow(id, 0);
  }

  async function deleteChannel() {
    const {id, version, config} = state.editing;
    const row = state.rows.get(id);
    if (!confirm('Delete the channel ' + config.name + '?' + (row && row.channel.processing ?
      '  It is running and will be stopped.' : ''))) {
      return;
    }
    try {
      await apiVersioned('DELETE', '/channels/' + id, undefined, version);
      removeRow(id);
      showEmptyEditor();
      toast('Deleted ' + config.name);
    } catch (e) {
      if (e.status === 412) {
        showBanner('This channel was changed elsewhere since you opened it, so it wasn’t deleted.', 'Reload',
          () => {
            setDirty(false);
            reloadEditing();
          });
      } else {
        toast(e.message, true);
      }
    }
  }

  // ---- Changes made elsewhere ----
  async function configurationChanged(data) {
    if (data.channel) {
      setRow(data.channel);
      updateDatalists();
      render();
    } else {
      refetchRow(data.id);
    }
    const editing = state.editing && state.editing.id === data.id;
    if (!editing || state.saving || data.version === state.editing.version) {
      updateRunState();
      return;
    }
    if (state.dirty) {
      showBanner('This channel was changed elsewhere.  Saving will be refused; reload to see the change (your ' +
        'changes are lost).', 'Reload', () => {
        setDirty(false);
        reloadEditing();
      });
    } else {
      reloadEditing();
    }
  }

  function channelRemoved(data) {
    removeRow(data.id);
    if (state.editing && state.editing.id === data.id && !state.saving) {
      if (state.dirty) {
        showBanner('This channel was deleted elsewhere.  Use Duplicate to save your changes as a new channel.');
      } else {
        showEmptyEditor();
        toast('The channel was deleted elsewhere');
      }
    }
  }

  async function subscribe() {
    subscriptions.push(await live.subscribe('playlist', {}, {
      json: (data) => {
        if (data.type === 'channel.added' || data.type === 'channel.changed') {
          configurationChanged(data);
        } else if (data.type === 'channel.removed') {
          channelRemoved(data);
        } else if (data.type && data.type.startsWith('alias')) {
          reloadAliasListsSoon();
        }
      },
      resubscribed: loadChannels,
      error: (message) => toast(message.detail || message.title, true)
    }));
    // Starting and stopping: a channel's statuses come and go
    subscriptions.push(await live.subscribe('channels.status', {}, {
      json: (data) => {
        if (data.type === 'channel.status' && data.status && data.status.channelId) {
          const row = state.rows.get(data.status.channelId);
          if (row && !row.channel.processing) {
            refetchRow(data.status.channelId);
          }
        } else if (data.type === 'channel.removed' && data.channelId) {
          refetchRow(data.channelId);
        }
      },
      error: () => {}
    }));
    if (disposed) {
      subscriptions.forEach((subscription) => subscription.close());
    }
  }

  let aliasListTimer = null;
  function reloadAliasListsSoon() {
    clearTimeout(aliasListTimer);
    aliasListTimer = setTimeout(async () => {
      try {
        state.aliasLists = (await api('GET', '/alias-lists')).items.map((list) => list.name);
        datalists.aliasLists.replaceChildren(...state.aliasLists.map((value) => el('option', {value})));
      } catch (e) {
        // Kept from before
      }
    }, 1000);
  }

  const beforeUnload = (event) => {
    if (state.dirty) {
      event.preventDefault();
    }
  };
  window.addEventListener('beforeunload', beforeUnload);

  (async () => {
    await loadReferenceData();
    await loadChannels();
    subscribe();
  })();

  return () => {
    disposed = true;
    clearTimeout(aliasListTimer);
    refetchTimers.forEach((timer) => clearTimeout(timer));
    window.removeEventListener('beforeunload', beforeUnload);
    subscriptions.forEach((subscription) => subscription.close());
  };
}
