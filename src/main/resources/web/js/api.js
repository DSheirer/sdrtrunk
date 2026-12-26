// REST client for the sdrtrunk web API.  Browser sessions send the CSRF token on state-changing requests.
export const API = '/api/v1';
let csrfToken = null;

export function setCsrfToken(token) {
  csrfToken = token;
}

// Called when the server no longer knows this browser's sign-in, for example after sdrtrunk restarted (sessions are
// kept in memory) or the session timed out.  The sign-in requests themselves are left out: refusing them is normal.
let unauthorizedHandler = () => {};
const SIGN_IN_PATHS = ['/auth/login', '/auth/register', '/auth/me'];

export function onUnauthorized(handler) {
  unauthorizedHandler = handler;
}

export function signInEnded() {
  unauthorizedHandler();
}

export class ApiError extends Error {
  constructor(message, status, problem) {
    super(message);
    this.status = status;
    this.problem = problem;
  }
}

export async function api(method, path, body) {
  return (await request(method, path, body)).data;
}

// A request for a versioned resource: the response's version (ETag) is returned with its data, and ifMatch, when
// given, is sent as If-Match so the server refuses the change if the resource changed since it was read (412)
export async function apiVersioned(method, path, body, ifMatch) {
  return request(method, path, body, ifMatch);
}

async function request(method, path, body, ifMatch) {
  const headers = {};
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json';
  }
  if (csrfToken && method !== 'GET') {
    headers['X-CSRF-Token'] = csrfToken;
  }
  if (ifMatch) {
    headers['If-Match'] = ifMatch;
  }
  let response;
  try {
    response = await fetch(API + path, {
      method, headers, credentials: 'same-origin',
      body: body !== undefined ? JSON.stringify(body) : undefined
    });
  } catch (e) {
    // No answer at all: this device is offline, or sdrtrunk or its web server isn't running
    throw new Error('Can\u2019t reach sdrtrunk at ' + location.host + '.  Check the network connection and that ' +
      'sdrtrunk\u2019s web server is running.');
  }
  const version = response.headers.get('ETag');
  if (response.status === 204) {
    return {data: null, version};
  }
  const data = await response.json().catch(() => null);
  if (!response.ok) {
    if (response.status === 401 && !SIGN_IN_PATHS.includes(path)) {
      signInEnded();
    }
    throw new ApiError(describeProblem(data, response.status), response.status, data);
  }
  return {data, version};
}

// Query string from an object, leaving out empty values
export function query(params) {
  const search = new URLSearchParams();
  for (const [name, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') {
      search.set(name, value);
    }
  }
  const text = search.toString();
  return text ? '?' + text : '';
}

export function describeProblem(problem, status) {
  if (!problem) {
    return 'Request failed (' + status + ')';
  }
  let text = problem.detail || problem.title || ('Request failed (' + status + ')');
  if (problem.errors && problem.errors.length) {
    text += ': ' + problem.errors.map((e) => e.field + ' ' + e.message).join('; ');
  }
  return text;
}
