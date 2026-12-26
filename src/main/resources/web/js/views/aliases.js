// Aliases: the active playlist's aliases, one alias list at a time, with an editor for an alias's name, list,
// category, color and icon, its identifiers, monitoring priority, recording, streaming and actions.  Viewing needs
// playlist.read; changes need playlist.write.  Changes made elsewhere (the desktop editors, other browsers) arrive
// live: the list updates, and the editor reloads the alias it shows unless it has unsaved changes.
import {api, apiVersioned, query} from '../api.js';
import {live} from '../live.js';
import {el, prefs} from '../format.js';

const TALKGROUP_PROTOCOLS = ['AM', 'APCO25', 'DMR', 'DPMR', 'EDACS', 'FLEETSYNC', 'LTR', 'MOTOROLA_TYPE_II', 'MPT1327', 'NBFM',
  'NXDN', 'PASSPORT', 'TETRA', 'YSF'];
const RADIO_PROTOCOLS = ['APCO25', 'DMR', 'DPMR', 'EDACS', 'FLEX', 'MDC1200', 'MOTOROLA_TYPE_II', 'NXDN', 'PASSPORT', 'POCSAG',
  'TETRA'];
const PROTOCOL_LABELS = {APCO25: 'P25', MOTOROLA_TYPE_II: 'Motorola Type II', MDC1200: 'MDC-1200', MPT1327: 'MPT-1327',
  FLEETSYNC: 'Fleetsync', PASSPORT: 'Passport', POCSAG: 'POCSAG', DPMR: 'dPMR'};

// Identifier types the editor has fields for: [JSON name, label, kind].  Kinds: talkgroup (in the protocol's
// format), number (decimal, or hexadecimal with 0x), hex, text.  Other types are edited as JSON.
const ID_TYPES = {
  talkgroup: {label: 'Talkgroup', protocols: TALKGROUP_PROTOCOLS, fields: [['value', 'Talkgroup', 'talkgroup']]},
  talkgroupRange: {label: 'Talkgroup range', protocols: TALKGROUP_PROTOCOLS,
    fields: [['min', 'From', 'talkgroup'], ['max', 'To', 'talkgroup']]},
  radio: {label: 'Radio', protocols: RADIO_PROTOCOLS, fields: [['value', 'Radio', 'number']]},
  radioRange: {label: 'Radio range', protocols: RADIO_PROTOCOLS,
    fields: [['min', 'From', 'number'], ['max', 'To', 'number']]},
  p25FullyQualifiedTalkgroup: {label: 'P25 fully qualified talkgroup', protocol: 'APCO25',
    fields: [['wacn', 'WACN', 'hex'], ['system', 'System', 'hex'], ['value', 'Talkgroup', 'number']]},
  p25FullyQualifiedRadio: {label: 'P25 fully qualified radio', protocol: 'APCO25',
    fields: [['wacn', 'WACN', 'hex'], ['system', 'System', 'hex'], ['value', 'Radio', 'number']]},
  tetraTalkgroup: {label: 'TETRA talkgroup (MCC/MNC)', protocol: 'TETRA',
    fields: [['mcc', 'MCC', 'number'], ['mnc', 'MNC', 'number'], ['value', 'Talkgroup', 'number']]},
  tetraRadio: {label: 'TETRA radio (MCC/MNC)', protocol: 'TETRA',
    fields: [['mcc', 'MCC', 'number'], ['mnc', 'MNC', 'number'], ['value', 'Radio', 'number']]},
  dmrTimeslotTalkgroup: {label: 'DMR talkgroup (one timeslot)', protocol: 'DMR',
    fields: [['value', 'Talkgroup', 'talkgroup'], ['timeslot', 'Timeslot (1 or 2)', 'number']]},
  nxdnTypeDTalkgroup: {label: 'NXDN Type-D talkgroup', protocol: 'NXDN', fields: [['value', 'Talkgroup', 'number']]},
  nxdnTypeDTalkgroupRange: {label: 'NXDN Type-D talkgroup range', protocol: 'NXDN',
    fields: [['min', 'From', 'number'], ['max', 'To', 'number']]},
  nxdnTypeDRadio: {label: 'NXDN Type-D radio', protocol: 'NXDN', fields: [['value', 'Radio', 'number']]},
  nxdnTypeDRadioRange: {label: 'NXDN Type-D radio range', protocol: 'NXDN',
    fields: [['min', 'From', 'number'], ['max', 'To', 'number']]},
  statusID: {label: 'P25 user status', fields: [['status', 'Status', 'number']]},
  unitStatusID: {label: 'P25 unit status', fields: [['status', 'Status', 'number']]},
  callsign: {label: 'Callsign', fields: [['callsign', 'Callsign', 'text']]},
  esn: {label: 'ESN', fields: [['esn', 'ESN', 'text']]},
  dcs: {label: 'DCS code', fields: [['code', 'Code (for example N023)', 'text']]}
};
// Identifiers that are settings of the alias rather than identifiers: shown in their own fields
const SETTING_IDS = new Set(['priority', 'record', 'broadcastChannel']);
const ACTION_TYPES = {
  beepAction: {label: 'Beep'},
  clipAction: {label: 'Play audio clip', field: ['path', 'Audio file on the sdrtrunk computer']},
  scriptAction: {label: 'Run script', field: ['script', 'Script on the sdrtrunk computer']}
};
const PAGE_SIZES = [25, 50, 100, 250, 500];
const INTERVALS = [['ONCE', 'Once'], ['DELAYED_RESET', 'Once, again after the delay'],
  ['UNTIL_DISMISSED', 'Until dismissed']];

// ---- Value formats ----
const pad = (value, width) => String(value).padStart(width, '0');

function protocolLabel(protocol) {
  return PROTOCOL_LABELS[protocol] || (protocol || '').replaceAll('_', ' ');
}

// How a talkgroup of the protocol is written: Fleetsync and MPT-1327 as prefix-ident, LTR as area-home-talkgroup
function talkgroupFormat(protocol) {
  if (protocol === 'FLEETSYNC' || protocol === 'MPT1327') {
    return 'PPP-IIII: prefix 0-127, ident 0-8191';
  }
  if (protocol === 'LTR') {
    return 'A-HH-TTT: area 0-1, home 1-31, talkgroup 1-255';
  }
  return null;
}

function formatField(kind, protocol, value) {
  if (value === null || value === undefined || value === '') {
    return '';
  }
  if (kind === 'talkgroup' && (protocol === 'FLEETSYNC' || protocol === 'MPT1327')) {
    return pad((value >> 13) & 0x7F, 3) + '-' + pad(value & 0x1FFF, 4);
  }
  if (kind === 'talkgroup' && protocol === 'LTR') {
    return ((value >> 13) & 1) + '-' + pad((value >> 8) & 0x1F, 2) + '-' + pad(value & 0xFF, 3);
  }
  if (kind === 'hex') {
    return Number(value).toString(16).toUpperCase();
  }
  return String(value);
}

// The field's value from its text.  Throws with the reason when the text isn't valid.
function parseField(kind, protocol, text) {
  const value = text.trim();
  if (kind === 'text') {
    return value || null;
  }
  if (!value) {
    throw new Error('is required');
  }
  if (kind === 'talkgroup' && (protocol === 'FLEETSYNC' || protocol === 'MPT1327')) {
    const match = /^(\d{1,3})-(\d{1,4})$/.exec(value);
    if (!match || Number(match[1]) > 127 || Number(match[2]) > 8191) {
      throw new Error('must be PPP-IIII: prefix 0-127, ident 0-8191');
    }
    return (Number(match[1]) << 13) + Number(match[2]);
  }
  if (kind === 'talkgroup' && protocol === 'LTR') {
    const match = /^(\d)-(\d{1,2})-(\d{1,3})$/.exec(value);
    if (!match || Number(match[1]) > 1 || Number(match[2]) > 31 || Number(match[3]) > 255) {
      throw new Error('must be A-HH-TTT: area 0-1, home 1-31, talkgroup 1-255');
    }
    return (Number(match[1]) << 13) + (Number(match[2]) << 8) + Number(match[3]);
  }
  if (kind === 'hex') {
    if (!/^(0x)?[0-9a-f]+$/i.test(value)) {
      throw new Error('must be hexadecimal');
    }
    return parseInt(value.replace(/^0x/i, ''), 16);
  }
  if (/^\d+$/.test(value)) {
    return Number(value);
  }
  if (/^0x[0-9a-f]+$/i.test(value)) {
    return parseInt(value.substring(2), 16);
  }
  throw new Error('must be a number (or hexadecimal with 0x)');
}

// Short text for an identifier, as in the list
function describeId(id) {
  const type = ID_TYPES[id.type];
  const protocol = id.protocol ? protocolLabel(id.protocol) + ' ' : '';
  const tg = (value) => formatField('talkgroup', id.protocol, value);
  switch (id.type) {
    case 'talkgroup':
      return protocol + 'TG ' + tg(id.value);
    case 'talkgroupRange':
      return protocol + 'TG ' + tg(id.min) + '–' + tg(id.max);
    case 'radio':
      return protocol + 'radio ' + id.value;
    case 'radioRange':
      return protocol + 'radio ' + id.min + '–' + id.max;
    case 'p25FullyQualifiedTalkgroup':
    case 'p25FullyQualifiedRadio':
      return 'P25 ' + (id.type.endsWith('Radio') ? 'radio ' : 'TG ') + formatField('hex', null, id.wacn) + '.' +
        formatField('hex', null, id.system) + '.' + id.value;
    case 'dmrTimeslotTalkgroup':
      return 'DMR TG ' + tg(id.value) + ' slot ' + id.timeslot;
    case 'tetraTalkgroup':
    case 'tetraRadio':
      return 'TETRA ' + (id.type.endsWith('Radio') ? 'radio ' : 'TG ') + id.mcc + '-' + id.mnc + '-' + id.value;
    default:
      return type ? type.label : id.type;
  }
}

export function mount(container, toast, me) {
  const canWrite = !!me && me.permissions.includes('playlist.write');
  const state = {
    list: prefs.get('aliases.list', null),
    lists: [],
    rows: new Map(),      // alias id -> {alias, tr}: every alias of the list; the table shows one page of them
    page: 0,
    pageSize: prefs.get('aliases.pageSize', 25),
    broadcasts: [],       // broadcast configuration names
    editing: null,        // {id, version, config} of the alias in the editor; id null for a new alias
    dirty: false,
    saving: false,
    loadRequest: 0
  };
  let disposed = false;
  let subscription = null;
  let listTimer = null;

  // ---- Layout ----
  const listSelect = el('select', {'aria-label': 'Alias list'});
  const search = el('input', {type: 'search', placeholder: 'Name, category or identifier',
    'aria-label': 'Filter aliases'});
  const countLabel = el('span', {class: 'call-count'});
  const newButton = canWrite ? el('button', {type: 'button', text: 'New alias', onclick: () => newAlias()}) : null;
  const tbody = el('tbody');
  const previous = el('button', {type: 'button', class: 'secondary', text: '◀ Previous',
    onclick: () => goToPage(state.page - 1)});
  const next = el('button', {type: 'button', class: 'secondary', text: 'Next ▶',
    onclick: () => goToPage(state.page + 1)});
  const pageLabel = el('span', {class: 'page-label'});
  const pageSize = el('select', {'aria-label': 'Aliases per page'},
    ...PAGE_SIZES.map((size) => el('option', {value: size, text: size + ' per page',
      selected: size === state.pageSize})));
  pageSize.addEventListener('change', () => {
    // Keep the first alias of the page in view
    const first = state.page * state.pageSize;
    state.pageSize = Number(pageSize.value);
    prefs.set('aliases.pageSize', state.pageSize);
    state.page = Math.floor(first / state.pageSize);
    render();
  });
  const listPanel = el('section', {class: 'panel alias-list-panel'},
    el('h2', {text: 'Aliases'}),
    el('div', {class: 'controls'}, el('label', {class: 'inline-label'}, 'List ', listSelect), search, countLabel,
      newButton),
    el('div', {class: 'pager'}, previous, pageLabel, next, pageSize),
    el('div', {class: 'table-wrap alias-table-wrap'}, el('table', {class: 'grid aliases'},
      el('colgroup', {}, el('col', {class: 'acol-name'}), el('col', {class: 'acol-group'}),
        el('col', {class: 'acol-ids'}), el('col', {class: 'acol-monitor'}), el('col', {class: 'acol-flags'})),
      el('thead', {}, el('tr', {}, el('th', {text: 'Name'}), el('th', {text: 'Category'}),
        el('th', {text: 'Identifiers'}), el('th', {text: 'Monitor'}), el('th', {text: ''}))),
      tbody)));
  const editorPanel = el('section', {class: 'panel alias-editor-panel'});
  const datalists = {
    lists: el('datalist', {id: 'alias-lists'}),
    groups: el('datalist', {id: 'alias-groups'}),
    icons: el('datalist', {id: 'alias-icons'})
  };
  container.append(el('div', {class: 'aliases-layout'}, listPanel, editorPanel), ...Object.values(datalists));
  showEmptyEditor();

  listSelect.addEventListener('change', () => {
    if (!confirmDiscard()) {
      listSelect.value = state.list;
      return;
    }
    selectList(listSelect.value);
  });
  search.addEventListener('input', applyFilter);

  // ---- Alias lists and the aliases of the selected list ----
  async function loadLists() {
    try {
      const page = await api('GET', '/alias-lists');
      if (disposed) {
        return;
      }
      state.lists = page.items;
      const names = state.lists.map((list) => list.name);
      if (state.list && !names.includes(state.list)) {
        names.push(state.list);
      }
      listSelect.replaceChildren(...names.map((name) => {
        const list = state.lists.find((item) => item.name === name);
        return el('option', {value: name, text: name + (list ? ' (' + list.aliasCount + ')' : ''),
          selected: name === state.list});
      }));
      datalists.lists.replaceChildren(...names.map((name) => el('option', {value: name})));
      if (!state.list && names.length) {
        selectList(names[0]);
      } else if (!names.length) {
        countLabel.textContent = 'No alias lists';
      }
    } catch (e) {
      toast(e.message, true);
    }
  }

  // Alias counts change as aliases are added, moved and deleted
  function reloadListsSoon() {
    clearTimeout(listTimer);
    listTimer = setTimeout(loadLists, 500);
  }

  async function selectList(name) {
    state.list = name;
    prefs.set('aliases.list', name);
    listSelect.value = name;
    showEmptyEditor();
    await loadAliases();
  }

  async function loadAliases() {
    const request = ++state.loadRequest;
    const aliases = [];
    countLabel.textContent = 'Loading…';
    try {
      let cursor = null;
      do {
        const page = await api('GET', '/aliases' + query({list: state.list, limit: 500, cursor}));
        aliases.push(...page.items);
        cursor = page.nextCursor;
      } while (cursor && request === state.loadRequest);
    } catch (e) {
      toast(e.message, true);
    }
    if (disposed || request !== state.loadRequest) {
      return;
    }
    state.rows.clear();
    for (const alias of aliases) {
      setRow(alias);
    }
    state.page = 0;
    updateDatalists();
    render();
  }

  async function loadBroadcasts() {
    try {
      const page = await api('GET', '/broadcasts');
      state.broadcasts = page.items.map((broadcast) => broadcast.name).sort((a, b) => a.localeCompare(b));
    } catch (e) {
      state.broadcasts = [];
    }
  }

  // ---- List rows: all aliases of the list, in name order, shown a page at a time ----
  function setRow(alias) {
    let row = state.rows.get(alias.id);
    if (!row) {
      row = {alias, tr: el('tr', {onclick: () => openAlias(row.alias.id)})};
      state.rows.set(alias.id, row);
    }
    row.alias = alias;
    fillRow(row);
  }

  function upsertRow(alias) {
    setRow(alias);
    render();
  }

  function compareNames(a, b) {
    return (a.name || '').localeCompare(b.name || '', undefined, {numeric: true, sensitivity: 'base'}) || a.id - b.id;
  }

  function removeRow(id) {
    if (state.rows.delete(id)) {
      render();
    }
  }

  // The aliases that match the filter, in name order
  function shownRows() {
    return [...state.rows.values()].filter((row) => matches(row.alias))
      .sort((a, b) => compareNames(a.alias, b.alias));
  }

  // Shows the current page.  A page past the end (after deletes or a narrower filter) moves back to the last page.
  function render() {
    const rows = shownRows();
    const pages = Math.max(1, Math.ceil(rows.length / state.pageSize));
    state.page = Math.min(Math.max(0, state.page), pages - 1);
    const start = state.page * state.pageSize;
    tbody.replaceChildren(...rows.slice(start, start + state.pageSize).map((row) => row.tr));
    pageLabel.textContent = 'Page ' + (state.page + 1) + ' of ' + pages;
    previous.disabled = state.page === 0;
    next.disabled = state.page >= pages - 1;
    countLabel.textContent = rows.length === state.rows.size ? state.rows.size + ' aliases' :
      rows.length + ' of ' + state.rows.size + ' aliases';
    markSelected();
  }

  function goToPage(page) {
    state.page = page;
    render();
    tbody.closest('.table-wrap').scrollTop = 0;
  }

  // Shows the page with the alias, for example after creating or renaming it
  function showAliasPage(id) {
    const index = shownRows().findIndex((row) => row.alias.id === id);
    if (index >= 0) {
      state.page = Math.floor(index / state.pageSize);
      render();
    }
  }

  function fillRow(row) {
    const alias = row.alias;
    const ids = (alias.ids || []).filter((id) => !SETTING_IDS.has(id.type));
    const idText = ids.map(describeId).join(', ');
    const priority = (alias.ids || []).find((id) => id.type === 'priority');
    const record = (alias.ids || []).some((id) => id.type === 'record');
    const streams = (alias.ids || []).filter((id) => id.type === 'broadcastChannel').map((id) => id.channel);
    const flags = [record ? 'Rec' : null, streams.length ? 'Stream' : null].filter(Boolean).join(' ');
    const flagTitle = [record ? 'Records calls' : null,
      streams.length ? 'Streams to ' + streams.join(', ') : null].filter(Boolean).join('; ');
    const swatch = el('span', {class: 'alias-swatch'});
    swatch.style.background = alias.color || 'transparent';
    row.tr.replaceChildren(
      el('td', {title: alias.name}, swatch, alias.name),
      el('td', {text: alias.group || '', title: alias.group || ''}),
      el('td', {text: idText, title: idText}),
      el('td', {text: priority ? (priority.priority < 0 ? 'DNM' : String(priority.priority)) : '',
        title: priority ? (priority.priority < 0 ? 'Do not monitor' : 'Priority ' + priority.priority) : ''}),
      el('td', {class: 'alias-flags', text: flags, title: flagTitle}));
  }

  function matches(alias) {
    const text = search.value.trim().toLowerCase();
    if (!text) {
      return true;
    }
    const ids = (alias.ids || []).filter((id) => !SETTING_IDS.has(id.type)).map(describeId).join(' ');
    return [alias.name, alias.group, ids].some((value) => value && value.toLowerCase().includes(text));
  }

  function applyFilter() {
    state.page = 0;
    render();
  }

  function updateDatalists() {
    const groups = new Set();
    const icons = new Set();
    for (const row of state.rows.values()) {
      if (row.alias.group) {
        groups.add(row.alias.group);
      }
      if (row.alias.iconName) {
        icons.add(row.alias.iconName);
      }
    }
    datalists.groups.replaceChildren(...[...groups].sort().map((value) => el('option', {value})));
    datalists.icons.replaceChildren(...[...icons].sort().map((value) => el('option', {value})));
  }

  function markSelected() {
    for (const [id, row] of state.rows) {
      row.tr.classList.toggle('selected', !!state.editing && state.editing.id === id);
    }
  }

  // ---- Opening, creating and closing ----
  function confirmDiscard() {
    return !state.dirty || confirm('Discard the unsaved changes to ' + (state.editing && state.editing.config.name ?
      state.editing.config.name : 'this alias') + '?');
  }

  async function openAlias(id) {
    if (state.editing && state.editing.id === id) {
      return;
    }
    if (!confirmDiscard()) {
      return;
    }
    try {
      const {data, version} = await apiVersioned('GET', '/aliases/' + id);
      if (!disposed) {
        showEditor(data, version);
      }
    } catch (e) {
      toast(e.message, true);
    }
  }

  function newAlias(copyOf = null) {
    if (!confirmDiscard()) {
      return;
    }
    const config = copyOf ? Object.assign(structuredClone(copyOf), {id: null, name: copyOf.name + ' (copy)'}) :
      {id: null, name: '', list: state.list || '', group: null, color: '#000000', iconName: null,
        streamTalkgroupAlias: null, ids: [], actions: []};
    showEditor(config, null);
    if (copyOf) {
      setDirty(true);
    }
    editorPanel.querySelector('input[name=name]').focus();
  }

  function showEmptyEditor() {
    state.editing = null;
    setDirty(false);
    markSelected();
    editorPanel.replaceChildren(el('p', {class: 'note', text: canWrite ?
      'Choose an alias to see or change it, or create a new one.' : 'Choose an alias to see it.'}));
  }

  // ---- Editor ----
  function showEditor(config, version) {
    state.editing = {id: config.id ?? null, version, config};
    markSelected();
    // New identifiers start with the protocol the alias already uses
    const used = (config.ids || []).find((id) => id.protocol);
    if (used) {
      state.lastProtocol = used.protocol;
    }
    const ids = (config.ids || []).filter((id) => !SETTING_IDS.has(id.type)).map((id) => structuredClone(id));
    const actions = (config.actions || []).map((action) => structuredClone(action));
    const priority = (config.ids || []).find((id) => id.type === 'priority');
    const record = (config.ids || []).some((id) => id.type === 'record');
    const streams = new Set((config.ids || []).filter((id) => id.type === 'broadcastChannel')
      .map((id) => id.channel));

    const input = (name, attributes = {}) => el('input', Object.assign({name, disabled: !canWrite}, attributes));
    const field = (label, control, hint) => el('label', {class: 'alias-field'}, el('span', {text: label}), control,
      hint ? el('small', {class: 'note', text: hint}) : null);

    // General
    const name = input('name', {value: config.name || '', required: true, maxlength: 200});
    const list = input('list', {value: config.list || '', list: 'alias-lists', required: true});
    const group = input('group', {value: config.group || '', list: 'alias-groups'});
    const color = input('color', {type: 'color', value: config.color || '#000000'});
    const icon = input('iconName', {value: config.iconName || '', list: 'alias-icons'});

    // Monitoring and recording
    const monitor = el('select', {name: 'monitor', disabled: !canWrite},
      el('option', {value: 'default', text: 'Listen (default priority)'}),
      el('option', {value: 'priority', text: 'Listen with priority'}),
      el('option', {value: 'dnm', text: 'Do not monitor'}));
    monitor.value = !priority ? 'default' : (priority.priority < 0 ? 'dnm' : 'priority');
    const priorityValue = input('priority', {type: 'number', min: 1, max: 100, class: 'short',
      value: priority && priority.priority > 0 ? priority.priority : 100, 'aria-label': 'Priority'});
    const showPriority = () => {
      priorityValue.hidden = monitor.value !== 'priority';
    };
    monitor.addEventListener('change', showPriority);
    showPriority();
    const recordBox = input('record', {type: 'checkbox', checked: record});

    // Streaming
    const streamNames = [...new Set([...state.broadcasts, ...streams])].sort((a, b) => a.localeCompare(b));
    const streamBoxes = streamNames.map((stream) => el('label', {class: 'check'},
      input('stream', {type: 'checkbox', value: stream, checked: streams.has(stream)}), ' ' + stream,
      state.broadcasts.includes(stream) ? null : el('small', {class: 'note', text: ' (no such stream)'})));
    const streamAs = input('streamTalkgroupAlias', {type: 'number', min: 0, class: 'short',
      value: config.streamTalkgroupAlias ?? ''});

    // Identifiers and actions
    const idRows = el('div', {class: 'id-rows'});
    const actionRows = el('div', {class: 'id-rows'});
    ids.forEach((id) => idRows.append(identifierRow(id)));
    actions.forEach((action) => actionRows.append(actionRow(action)));
    const addId = canWrite ? el('select', {'aria-label': 'Add an identifier'},
      el('option', {value: '', text: 'Add identifier…'}),
      ...Object.entries(ID_TYPES).map(([type, definition]) => el('option', {value: type, text: definition.label})),
      el('option', {value: 'json', text: 'Other (JSON)…'})) : null;
    if (addId) {
      addId.addEventListener('change', () => {
        const type = addId.value;
        addId.value = '';
        if (!type) {
          return;
        }
        const definition = ID_TYPES[type];
        const id = type === 'json' ? {type: ''} : {type};
        if (definition && definition.protocols) {
          id.protocol = definition.protocols.includes(state.lastProtocol) ? state.lastProtocol :
            definition.protocols[0];
        } else if (definition && definition.protocol) {
          id.protocol = definition.protocol;
        }
        const row = identifierRow(id);
        idRows.append(row);
        setDirty(true);
        const first = row.querySelector('input, textarea');
        if (first) {
          first.focus();
        }
      });
    }
    const addAction = canWrite ? el('select', {'aria-label': 'Add an action'},
      el('option', {value: '', text: 'Add action…'}),
      ...Object.entries(ACTION_TYPES).map(([type, definition]) => el('option', {value: type, text: definition.label})))
      : null;
    if (addAction) {
      addAction.addEventListener('change', () => {
        const type = addAction.value;
        addAction.value = '';
        if (type) {
          actionRows.append(actionRow({type, interval: 'ONCE', period: 5}));
          setDirty(true);
        }
      });
    }

    // Buttons and banners
    const banner = el('div', {class: 'editor-banner', hidden: true});
    const dirtyNote = el('span', {class: 'note dirty-note'});
    const saveButton = el('button', {type: 'submit', text: config.id == null ? 'Create' : 'Save'});
    const buttons = canWrite ? el('div', {class: 'editor-buttons'}, saveButton,
      el('button', {type: 'button', class: 'secondary', text: config.id == null ? 'Cancel' : 'Revert',
        onclick: () => revert()}),
      config.id == null ? null : el('button', {type: 'button', class: 'secondary', text: 'Duplicate',
        onclick: () => newAlias(currentConfig(false) || config)}),
      config.id == null ? null : el('button', {type: 'button', class: 'secondary danger', text: 'Delete',
        onclick: () => deleteAlias()}),
      dirtyNote) : el('p', {class: 'note', text: 'Read only: changing aliases needs the playlist.write permission.'});

    const form = el('form', {class: 'alias-form', novalidate: true},
      el('h2', {text: config.id == null ? 'New alias' : config.name}),
      banner,
      el('div', {class: 'alias-grid'},
        field('Name', name), field('Alias list', list, 'A channel uses the aliases of its alias list'),
        field('Category', group), el('div', {class: 'alias-pair'}, field('Color', color), field('Icon', icon))),
      el('h3', {text: 'Monitoring'}),
      el('div', {class: 'alias-grid'},
        field('Audio', el('span', {class: 'inline'}, monitor, priorityValue),
          'Priority 1 plays first, 100 last.  Do not monitor: calls aren’t played live.'),
        el('label', {class: 'check alias-check'}, recordBox, ' Record calls')),
      el('h3', {text: 'Identifiers'}),
      idRows, addId,
      el('h3', {text: 'Streaming'}),
      streamNames.length ? el('div', {class: 'check-list'}, ...streamBoxes) :
        el('p', {class: 'note', text: 'No streams are configured.'}),
      el('div', {class: 'alias-grid'}, field('Stream as talkgroup', streamAs,
        'Streams send this talkgroup instead of the call’s')),
      el('h3', {text: 'Actions'}),
      actionRows, addAction,
      buttons);
    form.addEventListener('input', () => setDirty(true));
    form.addEventListener('change', () => setDirty(true));
    form.addEventListener('submit', (event) => {
      event.preventDefault();
      save();
    });
    editorPanel.replaceChildren(form);
    state.editor = {form, banner, dirtyNote, saveButton, idRows, actionRows};
    setDirty(false);

    // The editor's alias configuration, or null (with the reasons shown) when a field isn't valid
    function currentConfig(report = true) {
      const invalid = [...form.querySelectorAll('.invalid')];
      if (!name.value.trim()) {
        if (report) {
          markInvalid(name, 'is required');
          name.focus();
          toast('The alias needs a name', true);
        }
        return null;
      }
      if (!list.value.trim()) {
        if (report) {
          markInvalid(list, 'is required');
          list.focus();
          toast('The alias needs an alias list', true);
        }
        return null;
      }
      if (invalid.length) {
        if (report) {
          invalid[0].focus();
          toast('Fix the highlighted fields: ' + (invalid[0].title || 'not valid'), true);
        }
        return null;
      }
      const result = [...idRows.children].map((row) => row.identifier());
      if (monitor.value === 'dnm') {
        result.push({type: 'priority', priority: -1});
      } else if (monitor.value === 'priority') {
        const value = Number(priorityValue.value);
        if (!Number.isInteger(value) || value < 1 || value > 100) {
          if (report) {
            markInvalid(priorityValue, 'must be 1 to 100');
            toast('Priority must be 1 to 100', true);
          }
          return null;
        }
        result.push({type: 'priority', priority: value});
      }
      if (recordBox.checked) {
        result.push({type: 'record'});
      }
      for (const box of form.querySelectorAll('input[name=stream]:checked')) {
        result.push({type: 'broadcastChannel', channel: box.value});
      }
      const streamText = streamAs.value.trim();
      return {
        id: config.id ?? null, name: name.value.trim(), list: list.value.trim(), group: group.value.trim() || null,
        color: color.value, iconName: icon.value.trim() || null,
        streamTalkgroupAlias: streamText ? Number(streamText) : null,
        ids: result, actions: [...actionRows.children].map((row) => row.action())
      };
    }
    state.editor.currentConfig = currentConfig;
  }

  function markInvalid(control, message) {
    control.classList.toggle('invalid', !!message);
    control.title = message || '';
  }

  // One identifier: fields for the known types, JSON for the others
  function identifierRow(id) {
    const row = el('div', {class: 'id-row'});
    const definition = ID_TYPES[id.type];
    let current = id;

    function render() {
      const parts = [el('span', {class: 'id-type', text: definition ? definition.label : 'Other'})];
      if (!definition) {
        const area = el('textarea', {class: 'json', rows: '2', spellcheck: 'false', disabled: !canWrite,
          'aria-label': 'Identifier as JSON'});
        area.value = JSON.stringify(current);
        area.addEventListener('input', () => {
          try {
            const parsed = JSON.parse(area.value);
            if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed) || !parsed.type) {
              throw new Error('needs an object with a type');
            }
            current = parsed;
            markInvalid(area, null);
          } catch (e) {
            markInvalid(area, 'not valid JSON: ' + e.message);
          }
        });
        if (!current.type) {
          markInvalid(area, 'needs an object with a type');
        }
        parts.push(area);
      } else {
        if (definition.protocols) {
          const protocol = el('select', {disabled: !canWrite, 'aria-label': 'Protocol'},
            ...definition.protocols.map((value) => el('option', {value, text: protocolLabel(value),
              selected: value === current.protocol})));
          protocol.addEventListener('change', () => {
            current.protocol = protocol.value;
            state.lastProtocol = protocol.value;
            render();
          });
          parts.push(protocol);
        }
        for (const [name, label, kind] of definition.fields) {
          const format = kind === 'talkgroup' ? talkgroupFormat(current.protocol) : null;
          const box = el('input', {disabled: !canWrite, 'aria-label': label,
            placeholder: format ? format.split(':')[0] : label, class: kind === 'text' ? 'medium' : 'short',
            value: formatField(kind, current.protocol, current[name])});
          box.title = format || '';
          const check = () => {
            try {
              current[name] = parseField(kind, current.protocol, box.value);
              markInvalid(box, null);
              box.title = format || '';
            } catch (e) {
              markInvalid(box, label + ' ' + e.message);
            }
          };
          box.addEventListener('input', check);
          if (kind !== 'text' && (current[name] === null || current[name] === undefined)) {
            markInvalid(box, label + ' is required');
          }
          parts.push(el('label', {class: 'id-field'}, el('span', {text: label}), box));
        }
      }
      if (canWrite) {
        parts.push(el('button', {type: 'button', class: 'secondary remove', text: '✕', title: 'Remove',
          'aria-label': 'Remove', onclick: () => {
            row.remove();
            setDirty(true);
          }}));
      }
      row.replaceChildren(...parts);
    }

    row.identifier = () => current;
    render();
    return row;
  }

  function actionRow(action) {
    const definition = ACTION_TYPES[action.type];
    const current = action;
    const row = el('div', {class: 'id-row'});
    const parts = [el('span', {class: 'id-type', text: definition ? definition.label : action.type})];
    if (definition && definition.field) {
      const [name, label] = definition.field;
      const box = el('input', {class: 'wide', disabled: !canWrite, placeholder: label, 'aria-label': label,
        value: current[name] || ''});
      box.addEventListener('input', () => {
        current[name] = box.value.trim() || null;
      });
      parts.push(box);
    }
    const interval = el('select', {disabled: !canWrite, 'aria-label': 'When'},
      ...INTERVALS.map(([value, text]) => el('option', {value, text, selected: value === current.interval})));
    const period = el('input', {type: 'number', min: 1, class: 'short', disabled: !canWrite, value: current.period ?? 5,
      'aria-label': 'Delay in seconds'});
    const periodLabel = el('label', {class: 'id-field'}, el('span', {text: 'Delay (s)'}), period);
    const showPeriod = () => {
      periodLabel.hidden = interval.value !== 'DELAYED_RESET';
    };
    interval.addEventListener('change', () => {
      current.interval = interval.value;
      showPeriod();
    });
    period.addEventListener('input', () => {
      const value = Number(period.value);
      markInvalid(period, Number.isInteger(value) && value > 0 ? null : 'Delay must be a whole number of seconds');
      current.period = value;
    });
    showPeriod();
    parts.push(interval, periodLabel);
    if (canWrite) {
      parts.push(el('button', {type: 'button', class: 'secondary remove', text: '✕', title: 'Remove',
        'aria-label': 'Remove', onclick: () => {
          row.remove();
          setDirty(true);
        }}));
    }
    row.replaceChildren(...parts);
    row.action = () => current;
    return row;
  }

  function setDirty(dirty) {
    state.dirty = dirty && canWrite;
    if (state.editor && state.editing) {
      state.editor.dirtyNote.textContent = state.dirty ? 'Unsaved changes' : '';
      state.editor.saveButton.disabled = !state.dirty && state.editing.id != null;
    }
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
      const {data, version} = await apiVersioned('GET', '/aliases/' + id);
      showEditor(data, version);
    } catch (e) {
      if (e.status === 404) {
        showEmptyEditor();
        toast('The alias was deleted');
      } else {
        toast(e.message, true);
      }
    }
  }

  function revert() {
    if (state.editing.id == null) {
      if (confirmDiscard()) {
        showEmptyEditor();
      }
    } else if (confirmDiscard()) {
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
      const {data, version} = creating ? await apiVersioned('POST', '/aliases', config) :
        await apiVersioned('PUT', '/aliases/' + state.editing.id, config, state.editing.version);
      if (data.list === state.list) {
        setRow(data);
        updateDatalists();
        showAliasPage(data.id);
      } else {
        removeRow(data.id);
      }
      showEditor(data, version);
      reloadListsSoon();
      toast(creating ? 'Created ' + data.name : 'Saved ' + data.name);
    } catch (e) {
      if (e.status === 412) {
        showBanner('This alias was changed elsewhere since you opened it, so your changes weren’t saved.  ' +
          'Reload to see the current alias (your changes are lost), or copy what you need first.', 'Reload',
        () => {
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

  async function deleteAlias() {
    const {id, version, config} = state.editing;
    if (!confirm('Delete the alias ' + config.name + '?')) {
      return;
    }
    try {
      await apiVersioned('DELETE', '/aliases/' + id, undefined, version);
      removeRow(id);
      showEmptyEditor();
      reloadListsSoon();
      toast('Deleted ' + config.name);
    } catch (e) {
      if (e.status === 412) {
        showBanner('This alias was changed elsewhere since you opened it, so it wasn’t deleted.', 'Reload',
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
  async function aliasChanged(data) {
    const editing = state.editing && state.editing.id === data.id;
    if (editing && (state.saving || data.version === state.editing.version)) {
      return;
    }
    if (data.list !== state.list && !state.rows.has(data.id) && !editing) {
      reloadListsSoon();
      return;
    }
    try {
      const {data: alias, version} = await apiVersioned('GET', '/aliases/' + data.id);
      if (disposed) {
        return;
      }
      if (alias.list === state.list) {
        upsertRow(alias);
        updateDatalists();
      } else {
        removeRow(alias.id);
      }
      if (state.editing && state.editing.id === alias.id && version !== state.editing.version && !state.saving) {
        if (state.dirty) {
          showBanner('This alias was changed elsewhere.  Saving will be refused; reload to see the change (your ' +
            'changes are lost).', 'Reload', () => {
            setDirty(false);
            reloadEditing();
          });
        } else {
          showEditor(alias, version);
        }
      }
    } catch (e) {
      if (e.status !== 404) {
        toast(e.message, true);
      }
    }
    reloadListsSoon();
  }

  function aliasRemoved(data) {
    removeRow(data.id);
    reloadListsSoon();
    if (state.editing && state.editing.id === data.id && !state.saving) {
      if (state.dirty) {
        showBanner('This alias was deleted elsewhere.  Your changes can’t be saved to it; use Duplicate to ' +
          'save them as a new alias.');
      } else {
        showEmptyEditor();
        toast('The alias was deleted elsewhere');
      }
    }
  }

  async function subscribe() {
    subscription = await live.subscribe('playlist', {}, {
      json: (data) => {
        if (data.type === 'alias.added' || data.type === 'alias.changed') {
          aliasChanged(data);
        } else if (data.type === 'alias.removed') {
          aliasRemoved(data);
        }
      },
      resubscribed: () => {
        loadLists();
        loadAliases();
      },
      error: (message) => toast(message.detail || message.title, true)
    });
    if (disposed) {
      subscription.close();
    }
  }

  // Leaving the page with unsaved changes asks first
  const beforeUnload = (event) => {
    if (state.dirty) {
      event.preventDefault();
    }
  };
  window.addEventListener('beforeunload', beforeUnload);

  (async () => {
    await loadBroadcasts();
    await loadLists();
    if (state.list && !state.rows.size) {
      await loadAliases();
    }
    subscribe();
  })();

  return () => {
    disposed = true;
    clearTimeout(listTimer);
    window.removeEventListener('beforeunload', beforeUnload);
    if (subscription) {
      subscription.close();
    }
  };
}
