// Operator: run the radio remotely.  Tuners with their status, enable/disable and tuning; channels of the active
// playlist with what each one is doing, and start/stop.  Everything updates live; controls appear only with the
// permission for them (tuner.control, channel.control).
import {api, query} from '../api.js';
import {live} from '../live.js';
import {el, identifier, megahertz} from '../format.js';

// Decoder states that mean traffic is passing
const BUSY_STATES = new Set(['ACTIVE', 'CALL', 'DATA', 'ENCRYPTED']);

export function mount(container, toast, me) {
  const can = (permission) => me.permissions.includes(permission);
  const subscriptions = [];
  const timers = [];
  let disposed = false;

  if (can('tuner.read')) {
    container.append(tunersPanel());
  }
  container.append(channelsPanel());

  return () => {
    disposed = true;
    subscriptions.forEach((subscription) => subscription.then((handle) => handle.close()));
    timers.forEach((timer) => clearInterval(timer));
  };

  // -------------------------------------------------------------------------------------------------------------
  // Tuners
  // -------------------------------------------------------------------------------------------------------------

  function tunersPanel() {
    const canControl = can('tuner.control');
    const rows = new Map();
    const body = el('tbody');
    const empty = el('p', {class: 'note', text: 'No tuners.', hidden: true});

    const panel = el('section', {class: 'panel'}, el('h2', {text: 'Tuners'}),
      el('div', {class: 'table-wrap'}, el('table', {class: 'grid'},
        el('thead', {}, el('tr', {},
          el('th', {text: 'Tuner'}), el('th', {text: 'Status'}), el('th', {class: 'num', text: 'Center'}),
          el('th', {class: 'num', text: 'Sample rate'}), el('th', {class: 'num', text: 'Channels'}),
          canControl ? el('th', {text: ''}) : null)),
        body)), empty);

    function update(tuner) {
      let row = rows.get(tuner.key);
      if (!row) {
        row = tunerRow(tuner.key, canControl);
        rows.set(tuner.key, row);
        body.append(row.tr);
      }
      row.update(tuner);
      empty.hidden = rows.size > 0;
    }

    function remove(key) {
      const row = rows.get(key);
      if (row) {
        row.tr.remove();
        rows.delete(key);
      }
      empty.hidden = rows.size > 0;
    }

    async function reload() {
      try {
        const page = await api('GET', '/tuners');
        const keys = new Set(page.items.map((tuner) => tuner.key));
        [...rows.keys()].filter((key) => !keys.has(key)).forEach(remove);
        page.items.forEach(update);
      } catch (e) {
        if (!disposed) {
          toast(e.message, true);
        }
      }
    }

    subscriptions.push(live.subscribe('tuners.status', {}, {
      json: (data) => {
        if (data.type === 'snapshot') {
          data.tuners.forEach(update);
        } else if (data.type === 'tuner.status') {
          update(data.tuner);
        } else if (data.type === 'tuner.removed') {
          remove(data.key);
        }
      },
      resubscribed: reload,
      error: (message) => toast(message.detail || message.title, true)
    }));

    //Tuning and channel counts change without a tuner status message when channels start and stop
    timers.push(setInterval(reload, 5000));
    reload();
    return panel;
  }

  function tunerRow(key, canControl) {
    const name = el('span');
    const kind = el('span', {class: 'note'});
    const status = el('span');
    const error = el('div', {class: 'error-text', hidden: true});
    const center = el('td', {class: 'num nowrap'});
    const rate = el('td', {class: 'num nowrap'});
    const channels = el('td', {class: 'num'});
    const tr = el('tr', {}, el('td', {}, name, ' ', kind), el('td', {}, status, error), center, rate, channels);
    let tuner = null;

    const enableButton = el('button', {type: 'button', class: 'secondary'});
    const frequencyInput = el('input', {type: 'number', step: '0.0001', min: '0', class: 'frequency',
      'aria-label': 'Center frequency in MHz', placeholder: 'MHz'});
    const tuneButton = el('button', {type: 'button', class: 'secondary', text: 'Tune'});

    if (canControl) {
      const tuneForm = el('form', {class: 'inline'}, frequencyInput, tuneButton);
      tr.append(el('td', {class: 'actions'}, enableButton, tuneForm));

      enableButton.addEventListener('click', async () => {
        const enable = !tuner.enabled;
        if (!enable && tuner.channelCount > 0 && !confirm('Disable ' + tuner.name + '?  The ' + tuner.channelCount +
            ' channel(s) using it stop.')) {
          return;
        }
        enableButton.disabled = true;
        try {
          update(await api('POST', '/tuners/' + encodeURIComponent(key) + (enable ? '/enable' : '/disable')));
        } catch (e) {
          toast(e.message, true);
        } finally {
          enableButton.disabled = false;
        }
      });

      const tune = async (event) => {
        event.preventDefault();
        const megahertzValue = Number(frequencyInput.value);
        if (!frequencyInput.value || !(megahertzValue > 0)) {
          toast('Enter the center frequency in MHz', true);
          return;
        }
        tuneButton.disabled = true;
        try {
          update(await api('PUT', '/tuners/' + encodeURIComponent(key) + '/frequency',
            {frequency: Math.round(megahertzValue * 1e6)}));
          frequencyInput.value = '';
          toast('Tuned ' + tuner.name + ' to ' + megahertz(tuner.frequency));
        } catch (e) {
          toast(e.message, true);
        } finally {
          tuneButton.disabled = false;
          updateControls();
        }
      };
      tuneForm.addEventListener('submit', tune);
    }

    function running() {
      return tuner && tuner.status === 'ENABLED' && tuner.frequency !== null;
    }

    function updateControls() {
      enableButton.textContent = tuner.enabled ? 'Disable' : 'Enable';
      const tunable = running() && !tuner.sampleRateLocked;
      frequencyInput.disabled = !tunable;
      tuneButton.disabled = !tunable;
      const why = !running() ? 'The tuner isn\'t running' :
        tuner.sampleRateLocked ? 'Channels are using the tuner, so its frequency is locked' : '';
      frequencyInput.title = why;
      tuneButton.title = why;
    }

    function update(next) {
      tuner = next;
      name.textContent = tuner.name;
      kind.textContent = tuner.tunerType || tuner.tunerClass || '';
      status.textContent = tuner.status.charAt(0) + tuner.status.slice(1).toLowerCase().replaceAll('_', ' ');
      status.className = 'status-' + tuner.status.toLowerCase();
      error.textContent = tuner.error || '';
      error.hidden = !tuner.error;
      center.textContent = tuner.frequency ? megahertz(tuner.frequency) : '';
      rate.textContent = tuner.sampleRate ? (tuner.sampleRate / 1e6).toFixed(3) + ' MS/s' : '';
      channels.textContent = running() ? String(tuner.channelCount) + (tuner.sampleRateLocked ? ' (locked)' : '') : '';
      channels.title = tuner.sampleRateLocked ? 'Frequency and sample rate locked by the channels' : '';
      if (canControl) {
        updateControls();
      }
    }

    return {tr, update};
  }

  // -------------------------------------------------------------------------------------------------------------
  // Channels
  // -------------------------------------------------------------------------------------------------------------

  function channelsPanel() {
    const canControl = can('channel.control');
    const channels = new Map();     // id -> {channel, row, processing, sortKey}
    const statuses = new Map();     // status key -> status
    const refetching = new Map();   // id -> timer
    const body = el('tbody');
    const search = el('input', {type: 'search', placeholder: 'Name, system or site',
      'aria-label': 'Filter channels'});
    const runningOnly = el('input', {type: 'checkbox'});
    const counts = el('span', {class: 'call-count'});
    const empty = el('p', {class: 'note', hidden: true});

    const panel = el('section', {class: 'panel'}, el('h2', {text: 'Channels'}),
      el('div', {class: 'controls'}, search, el('label', {}, runningOnly, ' Running only'), counts),
      el('div', {class: 'table-wrap'}, el('table', {class: 'grid channels'},
        // Fixed column widths: changing activity text doesn't resize the columns or wrap the rows
        el('colgroup', {}, el('col', {class: 'col-state'}), el('col', {class: 'col-name'}),
          el('col', {class: 'col-system'}), el('col', {class: 'col-site'}), el('col', {class: 'col-decoder'}),
          el('col', {class: 'col-frequency'}), el('col', {class: 'col-activity'}),
          canControl ? el('col', {class: 'col-action'}) : null),
        el('thead', {}, el('tr', {},
          el('th', {class: 'state', text: ''}), el('th', {text: 'Channel'}), el('th', {text: 'System'}),
          el('th', {text: 'Site'}), el('th', {text: 'Decoder'}), el('th', {class: 'num', text: 'Frequency'}),
          el('th', {text: 'Activity'}), canControl ? el('th', {text: ''}) : null)),
        body)), empty);

    search.addEventListener('input', applyFilter);
    runningOnly.addEventListener('change', applyFilter);

    function channelStatuses(id) {
      return [...statuses.values()].filter((status) => status.channelId === id)
        .sort((a, b) => a.key.localeCompare(b.key, undefined, {numeric: true}));
    }

    function upsert(channel) {
      let entry = channels.get(channel.id);
      if (!entry) {
        entry = {channel, row: channelRow(channel.id, canControl), processing: false, sortKey: null};
        channels.set(channel.id, entry);
      }
      entry.channel = channel;
      render(channel.id);
    }

    // Running channels first, then stopped ones; each group by system, site and name.  A row only moves when it
    // starts, stops or is renamed, not as its activity changes.
    function sortKey(channel, processing) {
      return [processing ? '0' : '1', channel.system, channel.site, channel.name]
        .map((value) => (value || '').toLowerCase()).join('\u0000') + '\u0000' + String(channel.id).padStart(10, '0');
    }

    function position(entry) {
      entry.row.remove();
      const next = [...channels.values()]
        .filter((other) => other !== entry && other.sortKey !== null && other.sortKey > entry.sortKey &&
          other.row.tr.isConnected)
        .sort((a, b) => (a.sortKey < b.sortKey ? -1 : 1))[0];
      if (next) {
        body.insertBefore(entry.row.tr, next.row.tr);
      } else {
        body.append(entry.row.tr);
      }
    }

    function removeChannel(id) {
      const entry = channels.get(id);
      if (entry) {
        entry.row.remove();
        channels.delete(id);
      }
      updateCounts();
    }

    function render(id) {
      const entry = channels.get(id);
      if (entry) {
        const current = channelStatuses(id);
        entry.processing = entry.channel.processing || current.length > 0;
        const key = sortKey(entry.channel, entry.processing);
        if (key !== entry.sortKey) {
          entry.sortKey = key;
          position(entry);
        }
        entry.row.update(entry.channel, current);
        entry.row.setHidden(!matches(entry));
      }
      updateCounts();
    }

    function matches(entry) {
      if (runningOnly.checked && !entry.processing) {
        return false;
      }
      const text = search.value.trim().toLowerCase();
      if (!text) {
        return true;
      }
      const channel = entry.channel;
      return [channel.name, channel.system, channel.site].some((value) => value && value.toLowerCase().includes(text));
    }

    function applyFilter() {
      for (const entry of channels.values()) {
        entry.row.setHidden(!matches(entry));
      }
      updateCounts();
    }

    function updateCounts() {
      const all = [...channels.values()];
      const shown = all.filter((entry) => !entry.row.hidden).length;
      const running = all.filter((entry) => entry.processing).length;
      counts.textContent = all.length + ' channels, ' + running + ' running' +
        (shown !== all.length ? ', ' + shown + ' shown' : '');
      empty.hidden = shown > 0;
      empty.textContent = all.length ? 'No channels match.' : 'The active playlist has no channels.';
    }

    // Reads one channel again: its processing state after a start, stop or the last status going away
    function refetch(id, delay = 300) {
      clearTimeout(refetching.get(id));
      refetching.set(id, setTimeout(async () => {
        refetching.delete(id);
        try {
          upsert(await api('GET', '/channels/' + id));
        } catch (e) {
          if (e.status === 404) {
            removeChannel(id);
          }
        }
      }, delay));
    }

    async function reload() {
      const loaded = [];
      let cursor = null;
      try {
        do {
          const page = await api('GET', '/channels' + query({limit: 500, cursor}));
          loaded.push(...page.items);
          cursor = page.nextCursor;
        } while (cursor && !disposed);
      } catch (e) {
        if (!disposed) {
          toast(e.message, true);
        }
        return;
      }
      const ids = new Set(loaded.map((channel) => channel.id));
      [...channels.keys()].filter((id) => !ids.has(id)).forEach(removeChannel);
      loaded.forEach(upsert);
    }

    async function start(id, action) {
      try {
        await api('POST', '/channels/' + id + '/' + action);
      } catch (e) {
        toast(e.message, true);
      }
      refetch(id, 0);
    }

    function channelRow(id, withControls) {
      const dot = el('span', {class: 'dot'});
      const name = el('td');
      const system = el('td');
      const site = el('td');
      const decoder = el('td', {class: 'nowrap'});
      const frequency = el('td', {class: 'num nowrap'});
      const activity = el('td');
      const tr = el('tr', {}, el('td', {class: 'state'}, dot), name, system, site, decoder, frequency, activity);
      const button = el('button', {type: 'button', class: 'secondary'});
      let subRows = [];
      let processing = false;
      let hidden = false;

      if (withControls) {
        tr.append(el('td', {class: 'actions'}, button));
        button.addEventListener('click', async () => {
          button.disabled = true;
          await start(id, processing ? 'stop' : 'start');
          button.disabled = false;
        });
      }

      // Text that may be cut off by the column width, with the whole text as the tooltip
      function setText(cell, text) {
        cell.textContent = text || '';
        cell.title = text || '';
      }

      function statusText(status) {
        const parts = [];
        if (status.state) {
          parts.push(status.state.charAt(0) + status.state.slice(1).toLowerCase());
        }
        const to = identifier(status.to);
        const from = identifier(status.from);
        if (to) {
          parts.push('to ' + to);
        }
        if (from) {
          parts.push('from ' + from);
        }
        if (status.talkerAlias) {
          parts.push('"' + status.talkerAlias + '"');
        }
        return parts.join(' · ');
      }

      function update(channel, channelStatuses) {
        processing = channel.processing || channelStatuses.length > 0;
        setText(name, channel.name);
        setText(system, channel.system);
        setText(site, channel.site);
        decoder.textContent = channel.decoder ? channel.decoder.replaceAll('_', ' ') : '';
        const frequencies = channel.source ? channel.source.frequencies : [];
        frequency.textContent = frequencies.length ? megahertz(frequencies[0]) +
          (frequencies.length > 1 ? ' +' + (frequencies.length - 1) : '') : '';
        if (withControls) {
          button.textContent = processing ? 'Stop' : 'Start';
        }

        //The channel's own status is on its row; timeslots and the traffic channels it started get a row each
        const own = channelStatuses.find((status) => status.key === String(id));
        const others = channelStatuses.filter((status) => status !== own);
        setText(activity, own ? statusText(own) : (processing && !channelStatuses.length ? 'Starting' : ''));
        const busy = channelStatuses.some((status) => BUSY_STATES.has(status.state));
        tr.className = (processing ? 'running' : '') + (busy ? ' busy' : '');

        subRows.forEach((row) => row.remove());
        subRows = others.map((status) => {
          const traffic = status.channelType === 'TRAFFIC';
          const label = (traffic ? 'Traffic' : 'Timeslot') + (status.timeslot ? ' ' + status.timeslot : '');
          return el('tr', {class: 'sub' + (BUSY_STATES.has(status.state) ? ' busy' : '')},
            el('td', {class: 'state'}, el('span', {class: 'dot'})), el('td', {class: 'note', text: label}),
            el('td', {text: status.system || ''}), el('td', {text: status.site || ''}),
            el('td', {class: 'nowrap', text: status.decoder ? status.decoder.replaceAll('_', ' ') : ''}),
            el('td', {class: 'num nowrap', text: status.frequency ? megahertz(status.frequency) : ''}),
            el('td', {text: statusText(status), title: statusText(status)}), withControls ? el('td') : null);
        });
        let anchor = tr;
        for (const row of subRows) {
          row.hidden = hidden;
          anchor.after(row);
          anchor = row;
        }
      }

      return {
        tr, update,
        get hidden() {
          return hidden;
        },
        setHidden(value) {
          hidden = value;
          tr.hidden = value;
          subRows.forEach((row) => { row.hidden = value; });
        },
        remove() {
          tr.remove();
          subRows.forEach((row) => row.remove());
        }
      };
    }

    // Statuses of the processing channels and their timeslots and traffic channels
    subscriptions.push(live.subscribe('channels.status', {}, {
      json: (data) => {
        if (data.type === 'snapshot') {
          statuses.clear();
          data.statuses.forEach((status) => statuses.set(status.key, status));
          [...channels.keys()].forEach(render);
        } else if (data.type === 'channel.status') {
          statuses.set(data.status.key, data.status);
          if (channels.has(data.status.channelId)) {
            render(data.status.channelId);
          }
        } else if (data.type === 'channel.removed') {
          statuses.delete(data.key);
          render(data.channelId);
          if (!channelStatuses(data.channelId).length) {
            refetch(data.channelId);
          }
        }
      },
      error: (message) => toast(message.detail || message.title, true)
    }));

    // Channels added, changed and deleted in the playlist
    subscriptions.push(live.subscribe('playlist', {}, {
      json: (data) => {
        if (data.type === 'channel.added' || data.type === 'channel.changed') {
          upsert(data.channel);
        } else if (data.type === 'channel.removed') {
          removeChannel(data.id);
        }
      },
      resubscribed: reload,
      error: (message) => toast(message.detail || message.title, true)
    }));

    reload();
    return panel;
  }
}
