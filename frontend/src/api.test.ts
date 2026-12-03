import { beforeEach, expect, test, vi } from 'vitest';
import { Api } from './api';

const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status });
const tokens = (n: number) => json(200, { accessToken: `a${n}`, refreshToken: `r${n}`, expiresIn: 900 });
const expired = () => json(401, { code: 'unauthorized' });
const empty = () => json(200, { items: [] });

let handler: (path: string, init: RequestInit) => Response | Promise<Response>;
const calls: { path: string; init: RequestInit }[] = [];
const ended = vi.fn();
let api: Api;

const header = (init: RequestInit, name: string) => (init.headers as Record<string, string>)[name];

beforeEach(async () => {
  sessionStorage.clear();
  calls.length = 0;
  ended.mockClear();
  api = new Api({
    baseUrl: '',
    storage: sessionStorage,
    retryDelayMs: 0,
    onSessionEnd: ended,
    fetch: async (url, init) => {
      const path = String(url).replace('/api/v1', '');
      calls.push({ path, init: init! });
      return handler(path, init!);
    },
  });
  handler = () => tokens(1);
  await api.login('ana@example.com', 'una clave bien larga');
  calls.length = 0;
});

test('dos peticiones con el token vencido renuevan una sola vez', async () => {
  handler = (path, init) =>
    path === '/auth/refresh' ? tokens(2) : header(init, 'Authorization') === 'Bearer a2' ? empty() : expired();
  await Promise.all([api.accounts(), api.activity()]);
  expect(calls.filter((c) => c.path === '/auth/refresh')).toHaveLength(1);
  expect(sessionStorage.getItem('zpenz.refresh')).toBe('r2');
});

test('solo guarda el token de renovación', () => {
  expect(JSON.stringify({ ...sessionStorage })).not.toContain('a1');
});

test('si se cae la conexión repite con la misma clave', async () => {
  let failures = 2;
  handler = () => {
    if (failures-- > 0) throw new TypeError('sin red');
    return json(201, {});
  };
  await api.transfer('clave-1', { from: 'a', to: 'b', amount: '1.00', date: '2026-12-03', description: 'x' });
  expect(calls.map((c) => header(c.init, 'Idempotency-Key'))).toEqual(['clave-1', 'clave-1', 'clave-1']);
});

test('un error de la API no se repite', async () => {
  handler = () => json(409, { code: 'insufficient-funds' });
  await expect(api.accounts()).rejects.toMatchObject({ code: 'insufficient-funds' });
  expect(calls).toHaveLength(1);
});

test('la renovación no se repite y conserva la sesión si se cae la conexión', async () => {
  handler = (path) => {
    if (path === '/auth/refresh') throw new TypeError('sin red');
    return expired();
  };
  await expect(api.accounts()).rejects.toMatchObject({ code: 'unavailable' });
  expect(calls.filter((c) => c.path === '/auth/refresh')).toHaveLength(1);
  expect(api.hasSession()).toBe(true);
});

test('una sesión rechazada se borra y avisa', async () => {
  handler = (path) => (path === '/auth/refresh' ? json(401, { code: 'invalid-session' }) : expired());
  await expect(api.accounts()).rejects.toMatchObject({ code: 'invalid-session' });
  expect(api.hasSession()).toBe(false);
  expect(ended).toHaveBeenCalledOnce();
});

test('al salir borra la sesión aunque falle la conexión', async () => {
  handler = () => {
    throw new TypeError('sin red');
  };
  await api.logout();
  expect(api.hasSession()).toBe(false);
});
