// Events: decode events (calls, data, commands, registrations and so on), newest first, with filters and live
// updates.  Click an event for all of its fields.
import {api, query} from '../api.js';
import {live} from '../live.js';
import {duration, el, identifier, megahertz, time} from '../format.js';

const CATEGORIES = [['VOICE_CALL', 'Voice call'], ['ENCRYPTED_CALL', 'Encrypted call'], ['DATA', 'Data'],
  ['COMMAND', 'Command'], ['REGISTRATION', 'Registration'], ['OTHER', 'Other']];
const CATEGORY_LABELS = Object.fromEntries(CATEGORIES);
const PROTOCOLS = ['AM', 'APCO25', 'APCO25_PHASE2', 'APRS', 'DGPS', 'DMR', 'DPMR', 'DSTAR', 'EDACS', 'FLEETSYNC', 'FLEX', 'LOJACK',
  'LTR', 'LTR_NET', 'M17', 'MDC1200', 'MOTOROLA_TYPE_II', 'MPT1327', 'NBFM', 'NXDN', 'PASSPORT', 'POCSAG', 'TAIT1200', 'TETRA',
  'YSF'];
const PAGE_SIZE = 50;

export function mount(container, toast) {
  const state = {
    filters: {},
    pages: [null],      // cursor of each page; the first page has none
    index: 0,
    anchor: null,       // 'until' that keeps the older pages stable while new events arrive
    rows: new Map(),    // rowKey -> row
    newCount: 0,
    loading: false
  };
  let subscription = null;
  let disposed = false;

  // ---- Layout ----
  const field = (name, label, attributes = {}) => el('label', {}, label,
    el('input', Object.assign({name}, attributes)));
  const choice = (name, label, values) => el('label', {}, label,
    el('select', {name}, el('option', {value: '', text: 'Any'}),
      ...values.map(([value, text]) => el('option', {value, text}))));
  const form = el('form', {class: 'filters'},
    field('talkgroup', 'Talkgroup', {placeholder: 'value or alias'}),
    field('radio', 'Radio', {placeholder: 'value or alias'}),
    field('talkerAlias', 'Talker alias'),
    choice('category', 'Category', CATEGORIES),
    choice('protocol', 'Protocol', PROTOCOLS.map((protocol) => [protocol, protocol.replaceAll('_', ' ')])),
    field('system', 'System'),
    field('details', 'Details', {placeholder: 'text in the details'}),
    field('since', 'Since', {type: 'datetime-local'}),
    field('until', 'Until', {type: 'datetime-local'}),
    el('div', {class: 'filter-buttons'},
      el('button', {type: 'submit', text: 'Search'}),
      el('button', {type: 'button', class: 'secondary', text: 'Clear', onclick: () => {
        form.reset();
        applyFilters();
      }})));
  form.addEventListener('submit', (event) => {
    event.preventDefault();
    applyFilters();
  });

  const liveBox = el('input', {type: 'checkbox', checked: true});
  const liveBadge = el('span', {class: 'live-badge', hidden: true, text: 'Live'});
  const newer = el('button', {type: 'button', class: 'secondary', text: '◀ Newer',
    onclick: () => loadPage(state.index - 1)});
  const older = el('button', {type: 'button', class: 'secondary', text: 'Older ▶',
    onclick: () => loadPage(state.index + 1)});
  const pageLabel = el('span', {class: 'page-label'});
  const status = el('span', {class: 'note'});
  const newBanner = el('button', {class: 'new-banner', type: 'button', hidden: true, onclick: () => loadPage(0)});
  const tbody = el('tbody');

  container.append(el('section', {class: 'panel'}, el('h2', {}, 'Events', liveBadge), form),
    el('section', {class: 'panel'},
      el('div', {class: 'pager'}, newer, pageLabel, older, status,
        el('label', {class: 'live-toggle', title: 'Add new events to the top of the first page as they happen.  ' +
          'Off, they wait behind a button, so the list holds still while you read it.'}, liveBox, ' Live')),
      newBanner,
      el('div', {class: 'table-wrap'}, el('table', {class: 'grid events'},
        // Fixed column widths: text that doesn't fit is cut off rather than wrapped, so rows don't change height
        el('colgroup', {}, ...['time', 'duration', 'category', 'type', 'system', 'frequency', 'to', 'from',
          'details'].map((name) => el('col', {class: 'ecol-' + name}))),
        el('thead', {}, el('tr', {}, el('th', {text: 'Time'}), el('th', {class: 'num', text: 'Duration'}),
          el('th', {text: 'Category'}), el('th', {text: 'Event'}), el('th', {text: 'System'}),
          el('th', {class: 'num', text: 'Frequency'}), el('th', {text: 'To'}), el('th', {text: 'From'}),
          el('th', {text: 'Details'}))),
        tbody))));

  liveBox.addEventListener('change', () => {
    if (liveBox.checked && state.newCount) {
      loadPage(0);
    }
  });

  // ---- Filters and paging ----
  function applyFilters() {
    const data = new FormData(form);
    const filters = {};
    for (const [name, value] of data.entries()) {
      if (value && String(value).trim()) {
        filters[name] = (name === 'since' || name === 'until') ? new Date(value).toISOString() : String(value).trim();
      }
    }
    state.filters = filters;
    loadPage(0);
  }

  async function loadPage(index) {
    if (state.loading || index < 0 || index >= state.pages.length) {
      return;
    }
    state.loading = true;
    status.textContent = 'Loading…';
    if (index === 0) {
      state.pages = [null];
      // Older pages list events up to this moment, so events arriving later don't shift them
      state.anchor = state.filters.until || new Date().toISOString();
    }
    try {
      const params = Object.assign({}, state.filters, {limit: PAGE_SIZE, cursor: state.pages[index]});
      if (index > 0) {
        params.until = state.anchor;
      }
      const page = await api('GET', '/events' + query(params));
      if (disposed) {
        return;
      }
      state.index = index;
      state.pages.length = index + 1;
      if (page.nextCursor) {
        state.pages.push(page.nextCursor);
      }
      showRows(page.items);
      state.newCount = 0;
      newBanner.hidden = true;
      status.textContent = page.items.length ? '' : 'No events';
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

  // Live events have an event key.  Stored events read back from the database don't, so they go by their id.
  function rowKey(event) {
    return event.eventKey ? 'key:' + event.eventKey : 'id:' + event.id;
  }

  function showRows(events) {
    state.rows.forEach((row) => row.remove());
    state.rows.clear();
    for (const event of events) {
      const row = eventRow(event);
      state.rows.set(rowKey(event), row);
      tbody.append(row.tr);
    }
  }

  // ---- Live updates: the first page without an 'until' filter ----
  function liveWanted() {
    return state.index === 0 && !state.filters.until;
  }

  async function updateLive() {
    const params = Object.assign({}, state.filters);
    if (!liveWanted()) {
      if (subscription) {
        subscription.close();
        subscription = null;
      }
      liveBadge.hidden = true;
      return;
    }
    liveBadge.hidden = false;
    if (subscription) {
      subscription.update(params);
      return;
    }
    subscription = await live.subscribe('events', params, {
      json: (data) => received(data),
      resubscribed: () => loadPage(0),
      error: (message) => toast(message.detail || message.title, true)
    });
    if (disposed) {
      subscription.close();
    }
  }

  function received(data) {
    if (data.type === 'event.created') {
      if (state.rows.has(rowKey(data.event))) {
        state.rows.get(rowKey(data.event)).update(data.event);
      } else if (liveBox.checked && !state.newCount) {
        prepend(data.event);
      } else {
        state.newCount++;
        newBanner.textContent = state.newCount + ' new event' + (state.newCount === 1 ? '' : 's') +
          ' - show them';
        newBanner.hidden = false;
      }
    } else if (data.type === 'event.updated') {
      const row = state.rows.get(rowKey(data.event));
      if (row) {
        row.update(data.event);
      }
    } else if (data.type === 'event.stored') {
      const row = state.rows.get('key:' + data.eventKey);
      if (row) {
        row.stored(data.id);
      }
    }
  }

  function prepend(event) {
    const row = eventRow(event, true);
    state.rows.set(rowKey(event), row);
    tbody.prepend(row.tr);
    status.textContent = '';
    // The page keeps its size: the oldest row moves to the next page
    while (state.rows.size > PAGE_SIZE) {
      const [key, last] = [...state.rows.entries()].pop();
      last.remove();
      state.rows.delete(key);
    }
  }

  // ---- Rows ----
  function eventRow(event, arrived) {
    const cells = Array.from({length: 9}, () => el('td'));
    cells[1].className = 'num nowrap';
    cells[5].className = 'num nowrap';
    const tr = el('tr', {class: arrived ? 'arrived' : null}, ...cells);
    let detail = null;
    let current = event;

    const set = (cell, text) => {
      cell.textContent = text || '';
      cell.title = text || '';
    };

    function update(next) {
      current = next;
      set(cells[0], time(next.startMs));
      set(cells[1], next.durationMs > 0 ? duration(next.durationMs) : '');
      set(cells[2], CATEGORY_LABELS[next.category] || next.category);
      set(cells[3], next.type);
      set(cells[4], next.system);
      set(cells[5], next.frequency ? megahertz(next.frequency) : '');
      set(cells[6], identifier(next.to));
      set(cells[7], identifier(next.from));
      set(cells[8], next.details);
      tr.classList.toggle('encrypted', next.category === 'ENCRYPTED_CALL');
      if (detail) {
        detail.replaceWith(detailRow());
      }
    }

    function detailRow() {
      const e = current;
      const items = [
        ['Event', e.type], ['Category', CATEGORY_LABELS[e.category] || e.category],
        ['Start', e.start ? new Date(e.start).toLocaleString() : ''],
        ['End', e.end ? new Date(e.end).toLocaleString() : ''],
        ['Duration', e.durationMs > 0 ? duration(e.durationMs) : ''],
        ['Protocol', e.protocol], ['System', e.system], ['Site', e.site], ['Channel', e.channel],
        ['Channel number', e.channelDescriptor], ['Frequency', e.frequency ? megahertz(e.frequency) : ''],
        ['Timeslot', e.timeslot > 0 ? String(e.timeslot) : ''],
        ['To', identifier(e.to)], ['From', identifier(e.from)], ['Talker alias', e.talkerAlias],
        ['Patched talkgroups', (e.patchedTalkgroups || []).map((t) => t.fullyQualified || t.value).join(', ')],
        ['Alias list', e.aliasList], ['Details', e.details], ['Stored id', e.id ? String(e.id) : 'not yet stored']
      ].filter(([, value]) => value);
      const list = el('dl', {}, ...items.flatMap(([name, value]) =>
        [el('dt', {text: name}), el('dd', {text: value})]));
      detail = el('tr', {class: 'event-detail'}, el('td', {colspan: '9'}, list));
      return detail;
    }

    tr.addEventListener('click', () => {
      if (detail) {
        detail.remove();
        detail = null;
        tr.classList.remove('selected');
      } else {
        tr.after(detailRow());
        tr.classList.add('selected');
      }
    });

    update(event);
    return {
      tr, update,
      stored(id) {
        current = Object.assign({}, current, {id});
        if (detail) {
          detail.replaceWith(detailRow());
        }
      },
      remove() {
        tr.remove();
        if (detail) {
          detail.remove();
        }
      }
    };
  }

  loadPage(0);

  return () => {
    disposed = true;
    if (subscription) {
      subscription.close();
    }
  };
}
