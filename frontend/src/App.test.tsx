import { cleanup, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, expect, test } from 'vitest';
import { Api } from './api';
import { App } from './App';
import { today } from './hooks';

const json = (status: number, body: unknown) => new Response(JSON.stringify(body), { status });
const salary = { id: 's', name: 'Salario', type: 'INCOME', balance: '0.00' };
const savings = { id: 'a', name: 'Ahorros', type: 'ASSET', balance: '50.00' };
const courses = { id: 'c', name: 'Cursos', type: 'EXPENSE', balance: '20.00' };
const entry = { id: 'e', date: '2026-12-01', description: 'Pago', reversalOf: null, lines: [
  { accountId: 'a', side: 'DEBIT', amount: '50.00' }, { accountId: 's', side: 'CREDIT', amount: '50.00' }] };

let calls: { route: string; key?: string; body: any }[];
let respond: (route: string) => Response | undefined;

function open() {
  const api = new Api({
    baseUrl: '', storage: sessionStorage, retryDelayMs: 0,
    fetch: async (url, init) => {
      const route = `${init!.method} ${String(url).replace('/api/v1', '').split('?')[0]}`;
      calls.push({ route, key: (init!.headers as Record<string, string>)['Idempotency-Key'], body: init!.body && JSON.parse(String(init!.body)) });
      const custom = respond(route);
      if (custom) return custom;
      switch (route) {
        case 'POST /auth/login': case 'POST /auth/refresh': return json(200, { accessToken: 'a', refreshToken: 'r', expiresIn: 900 });
        case 'GET /accounts': return json(200, { items: [salary, savings] });
        case 'GET /accounts/a/entries': return json(200, { items: [entry], nextCursor: null });
        case 'GET /activity': return json(200, { items: [{ id: '1', type: 'ACCOUNT_CREATED', occurredAt: '2026-12-03T10:00:00Z', resourceId: 'a' }] });
        default: return json(201, {});
      }
    },
  });
  render(<App api={api} />);
  return userEvent.setup();
}

beforeEach(() => { sessionStorage.clear(); calls = []; respond = () => undefined; });
afterEach(cleanup);

test('crear usuario también entra y muestra los saldos', async () => {
  const user = open();
  await user.click(screen.getByText('No tengo usuario: crear uno'));
  await user.type(screen.getByLabelText('Correo'), 'ana@example.com');
  await user.type(screen.getByLabelText(/Contraseña/), 'una clave bien larga');
  await user.click(screen.getByRole('button', { name: 'Crear usuario' }));
  expect(await screen.findByText('Ahorros')).toBeTruthy();
  expect(screen.getAllByText('$50,00')).toHaveLength(2);
  expect(calls.map((c) => c.route).slice(0, 2)).toEqual(['POST /auth/register', 'POST /auth/login']);
});

test('una contraseña incorrecta se explica', async () => {
  respond = () => json(401, { code: 'invalid-credentials' });
  const user = open();
  await user.type(screen.getByLabelText('Correo'), 'ana@example.com');
  await user.type(screen.getByLabelText('Contraseña'), 'mala');
  await user.click(screen.getByRole('button', { name: 'Entrar' }));
  expect((await screen.findByRole('alert')).textContent).toContain('no son correctos');
});

async function fillTransfer(user: ReturnType<typeof userEvent.setup>, amount: string) {
  await user.click(await screen.findByRole('button', { name: 'Transferir' }));
  await user.selectOptions(await screen.findByLabelText('Desde'), 's');
  await user.selectOptions(screen.getByLabelText('Hacia'), 'a');
  await user.type(screen.getByLabelText('Monto'), amount);
  await user.type(screen.getByLabelText('Descripción'), 'Pago');
  await user.click(screen.getAllByRole('button', { name: 'Transferir' })[1]!);
}

test('transferir manda el monto como texto y, si falla, reusa la clave', async () => {
  sessionStorage.setItem('zpenz.refresh', 'r0');
  let down = true;
  respond = (route) => (route === 'POST /transfers' && down ? json(503, {}) : undefined);
  const user = open();
  await fillTransfer(user, '70000,50');
  await screen.findByText(/No pudimos conectar/);
  down = false;
  await user.click(screen.getAllByRole('button', { name: 'Transferir' })[1]!);
  await screen.findByText(/Listo: transferiste \$70\.000,50/);
  const sent = calls.filter((c) => c.route === 'POST /transfers');
  expect(sent).toHaveLength(4);
  expect(new Set(sent.map((c) => c.key)).size).toBe(1);
  expect(sent[0]!.body).toMatchObject({ from: 's', to: 'a', amount: '70000.50' });
});

test('antes de transferir explica qué pasa con cada cuenta', async () => {
  sessionStorage.setItem('zpenz.refresh', 'r0');
  const user = open();
  await user.click(await screen.findByRole('button', { name: 'Transferir' }));
  await user.selectOptions(await screen.findByLabelText('Desde'), 's');
  await user.selectOptions(screen.getByLabelText('Hacia'), 'a');
  expect(screen.getByText('«Salario» sube: es el total que has recibido. «Ahorros» sube: es lo que tienes.')).toBeTruthy();
  await user.selectOptions(screen.getByLabelText('Hacia'), '');
  await user.selectOptions(screen.getByLabelText('Desde'), 'a');
  await user.selectOptions(screen.getByLabelText('Hacia'), 's');
  expect(screen.getByText('«Ahorros» baja: es lo que tienes. «Salario» baja: es el total que has recibido.')).toBeTruthy();
});

test('agrupa las cuentas y solo suma lo que tienes', async () => {
  sessionStorage.setItem('zpenz.refresh', 'r0');
  respond = (route) => (route === 'GET /accounts' ? json(200, { items: [courses, salary, savings, { ...savings, id: 'b', name: 'Banco', balance: '25.10' }] }) : undefined);
  open();
  expect((await screen.findByText('Total de lo que tienes')).parentElement!.textContent).toContain('$75,10');
  expect(screen.getAllByRole('region').map((r) => r.getAttribute('aria-label'))).toEqual(['Lo que tienes', 'Recibido', 'Gastado']);
});

test('no deja pasar de un ingreso a un gasto', async () => {
  sessionStorage.setItem('zpenz.refresh', 'r0');
  respond = (route) => (route === 'GET /accounts' ? json(200, { items: [salary, savings, courses] }) : undefined);
  const user = open();
  await user.click(await screen.findByRole('button', { name: 'Transferir' }));
  await user.selectOptions(await screen.findByLabelText('Desde'), 's');
  await user.selectOptions(screen.getByLabelText('Hacia'), 'c');
  expect(screen.getByRole('alert').textContent).toContain('cuenta de dinero');
  await user.type(screen.getByLabelText('Monto'), '1000');
  await user.type(screen.getByLabelText('Descripción'), 'Curso{Enter}');
  expect(calls.some((c) => c.route === 'POST /transfers')).toBe(false);
  await user.selectOptions(screen.getByLabelText('Hacia'), 'a');
  expect(screen.queryByRole('alert')).toBeNull();
  await user.click(screen.getAllByRole('button', { name: 'Transferir' })[1]!);
  await screen.findByText(/Listo: transferiste/);
});

test('un monto inválido no se envía', async () => {
  sessionStorage.setItem('zpenz.refresh', 'r0');
  const user = open();
  await fillTransfer(user, '70.000,50');
  expect(await screen.findByRole('alert')).toBeTruthy();
  expect(calls.some((c) => c.route === 'POST /transfers')).toBe(false);
});

test('deshacer pide confirmación y registra el reverso', async () => {
  sessionStorage.setItem('zpenz.refresh', 'r0');
  const user = open();
  await user.click(await screen.findByRole('button', { name: /Ahorros/ }));
  expect(await screen.findByText('+$50,00')).toBeTruthy();
  await user.click(screen.getByRole('button', { name: 'Deshacer' }));
  expect(calls.some((c) => c.route.includes('reversal'))).toBe(false);
  await user.click(screen.getByRole('button', { name: 'Sí, deshacer' }));
  await screen.findByRole('button', { name: 'Deshacer' });
  expect(calls.find((c) => c.route === 'POST /journal-entries/e/reversal')?.body.description).toBe('Reverso: Pago');
});

test('muestra la actividad', async () => {
  sessionStorage.setItem('zpenz.refresh', 'r0');
  const user = open();
  await user.click(await screen.findByRole('button', { name: 'Actividad' }));
  expect(await screen.findByText('Creaste una cuenta')).toBeTruthy();
  expect(screen.getByText('Ahorros (Dinero o bienes)')).toBeTruthy();
});

test('la actividad explica cada movimiento y lo pide una sola vez', async () => {
  sessionStorage.setItem('zpenz.refresh', 'r0');
  const items = Array.from({ length: 12 }, (_, i) => ({ id: String(i), type: 'ENTRY_POSTED', occurredAt: '2026-12-03T10:00:00Z', resourceId: `e${i}` }));
  let failing = true;
  respond = (route) => {
    if (route === 'GET /activity') return json(200, { items });
    if (route === 'GET /journal-entries/e0' && failing) return json(500, {});
    return route.startsWith('GET /journal-entries/') ? json(200, entry) : undefined;
  };
  const user = open();
  await user.click(await screen.findByRole('button', { name: 'Actividad' }));
  await screen.findByText(/No pudimos cargar el detalle/);
  failing = false;
  await user.click(screen.getByRole('button', { name: 'Reintentar' }));
  expect(await screen.findAllByText('Salario → Ahorros')).toHaveLength(10);
  expect(screen.getAllByText('$50,00')).toHaveLength(10);
  expect(screen.getAllByText('Pago')).toHaveLength(10);
  await user.click(screen.getByRole('button', { name: 'Ver más' }));
  expect(await screen.findAllByText('Salario → Ahorros')).toHaveLength(12);
  await user.click(screen.getByRole('button', { name: 'Cuentas' }));
  await user.click(screen.getByRole('button', { name: 'Actividad' }));
  expect(await screen.findAllByText('Salario → Ahorros')).toHaveLength(10);
  expect(calls.filter((c) => c.route === 'GET /journal-entries/e1')).toHaveLength(1);
});

test('una sesión terminada vuelve a la entrada', async () => {
  sessionStorage.setItem('zpenz.refresh', 'r0');
  respond = (route) => (route === 'POST /auth/refresh' ? json(401, { code: 'invalid-session' }) : undefined);
  open();
  expect(await screen.findByText('Tu sesión terminó. Entra otra vez.')).toBeTruthy();
});

test('salir borra la sesión', async () => {
  sessionStorage.setItem('zpenz.refresh', 'r0');
  const user = open();
  await user.click(await screen.findByRole('button', { name: 'Salir' }));
  expect(screen.getByRole('button', { name: 'Entrar' })).toBeTruthy();
  expect(sessionStorage.length).toBe(0);
});

test('la fecha es la local', () => {
  expect(today(new Date(2026, 11, 3, 23, 59))).toBe('2026-12-03');
});
