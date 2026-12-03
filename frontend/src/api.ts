import type { components } from './schema';

type Schemas = components['schemas'];
export type Account = Required<Schemas['Account']>;
export type AccountType = Account['type'];
export type EntryLine = Required<Schemas['EntryLine']>;
export type JournalEntry = Omit<Required<Schemas['JournalEntry']>, 'lines'> & { lines: EntryLine[] };
export type EntryPage = { items: JournalEntry[]; nextCursor?: string | null };
export type ActivityItem = Required<Schemas['ActivityItem']>;
type Tokens = Required<Schemas['Tokens']>;

export class ApiError extends Error {
  constructor(readonly code: string, message: string) {
    super(message);
  }
}

const MESSAGES: Record<string, string> = {
  'invalid-credentials': 'El correo o la contraseña no son correctos.',
  'email-already-registered': 'Ya hay un usuario con ese correo.',
  'too-many-attempts': 'Hubo demasiados intentos. Espera unos minutos y prueba otra vez.',
  'insufficient-funds': 'La cuenta de origen no tiene saldo suficiente.',
  'entry-already-reversed': 'Este movimiento ya se deshizo.',
  'entry-is-reversal': 'Este movimiento ya deshace otro y no se puede deshacer.',
  'invalid-session': 'Tu sesión terminó. Entra otra vez.',
  'validation-failed': 'Revisa los datos: hay alguno que no es válido.',
  unavailable: 'No pudimos conectar con el servidor. Puede estar despertando: prueba otra vez en un momento.',
};

const REFRESH_KEY = 'zpenz.refresh';
const RETRIES = 2;
/** Render puede tardar hasta 3 minutos en despertar la API. */
const TIMEOUT_MS = 200_000;

export interface Options {
  baseUrl: string;
  storage: Storage;
  fetch?: typeof fetch;
  retryDelayMs?: number;
  onSessionEnd?: () => void;
}

interface RequestOptions {
  body?: unknown;
  key?: string;
}

export class Api {
  private accessToken: string | null = null;
  private renewal: Promise<void> | null = null;
  /** Un asiento nunca cambia: se pide una sola vez. Se vacía al cerrar la sesión. */
  private readonly knownEntries = new Map<string, JournalEntry>();

  constructor(private readonly options: Options) {}

  onSessionEnd(listener: () => void) {
    this.options.onSessionEnd = listener;
  }

  hasSession(): boolean {
    return this.options.storage.getItem(REFRESH_KEY) !== null;
  }

  async register(email: string, password: string) {
    await this.send('POST', '/auth/register', { body: { email, password } });
  }

  async login(email: string, password: string) {
    this.keep(await this.json<Tokens>(await this.send('POST', '/auth/login', { body: { email, password } })));
  }

  async logout() {
    const refreshToken = this.options.storage.getItem(REFRESH_KEY);
    this.forget();
    if (refreshToken) {
      await this.send('POST', '/auth/logout', { body: { refreshToken } }).catch(() => undefined);
    }
  }

  async accounts() {
    return (await this.call<{ items: Account[] }>('GET', '/accounts')).items;
  }

  createAccount(key: string, body: Schemas['CreateAccountRequest']) {
    return this.call<Account>('POST', '/accounts', { body, key });
  }

  entries(accountId: string, cursor?: string) {
    const query = cursor ? `&cursor=${encodeURIComponent(cursor)}` : '';
    return this.call<EntryPage>('GET', `/accounts/${encodeURIComponent(accountId)}/entries?limit=20${query}`);
  }

  async entry(id: string): Promise<JournalEntry> {
    const known = this.knownEntries.get(id);
    if (known) return known;
    const entry = await this.call<JournalEntry>('GET', `/journal-entries/${encodeURIComponent(id)}`);
    if (this.hasSession()) this.knownEntries.set(id, entry);
    return entry;
  }

  async activity() {
    return (await this.call<{ items: ActivityItem[] }>('GET', '/activity?limit=50')).items;
  }

  transfer(key: string, body: Schemas['TransferRequest']) {
    return this.call<unknown>('POST', '/transfers', { body, key });
  }

  reverse(key: string, entryId: string, body: Schemas['ReverseJournalEntryRequest']) {
    return this.call<unknown>('POST', `/journal-entries/${encodeURIComponent(entryId)}/reversal`, { body, key });
  }

  /** Con sesión: renueva el token cuando hace falta y reintenta si se cae la conexión. */
  private async call<T>(method: string, path: string, request: RequestOptions = {}): Promise<T> {
    if (!this.accessToken) {
      await this.renew();
    }
    try {
      return await this.json<T>(await this.retrying(method, path, request));
    } catch (error) {
      if (!(error instanceof ApiError) || error.code !== 'unauthorized') {
        throw error;
      }
    }
    await this.renew();
    return this.json<T>(await this.retrying(method, path, request));
  }

  /** Repetir es seguro: las lecturas no cambian nada y los POST llevan siempre la misma clave. */
  private async retrying(method: string, path: string, request: RequestOptions): Promise<Response> {
    for (let attempt = 0; ; attempt++) {
      try {
        return await this.send(method, path, request, this.accessToken);
      } catch (error) {
        const retry = error instanceof ApiError && error.code === 'unavailable' && attempt < RETRIES;
        if (!retry) {
          throw error;
        }
        await new Promise((done) => setTimeout(done, (this.options.retryDelayMs ?? 2000) * (attempt + 1)));
      }
    }
  }

  /** Una renovación a la vez y sin reintentos: usar dos veces el refresh token cierra la sesión. */
  private renew(): Promise<void> {
    this.renewal ??= this.doRenew().finally(() => {
      this.renewal = null;
    });
    return this.renewal;
  }

  private async doRenew() {
    const refreshToken = this.options.storage.getItem(REFRESH_KEY);
    if (!refreshToken) {
      this.end();
      throw new ApiError('invalid-session', MESSAGES['invalid-session']!);
    }
    try {
      this.keep(await this.json<Tokens>(await this.send('POST', '/auth/refresh', { body: { refreshToken } })));
    } catch (error) {
      if (error instanceof ApiError && error.code === 'invalid-session') {
        this.end();
      }
      throw error;
    }
  }

  private async send(method: string, path: string, { body, key }: RequestOptions, token?: string | null) {
    const headers: Record<string, string> = {};
    if (body !== undefined) headers['Content-Type'] = 'application/json';
    if (key) headers['Idempotency-Key'] = key;
    if (token) headers['Authorization'] = `Bearer ${token}`;
    let response: Response;
    try {
      response = await (this.options.fetch ?? fetch)(`${this.options.baseUrl}/api/v1${path}`, {
        method,
        headers,
        body: body === undefined ? undefined : JSON.stringify(body),
        signal: AbortSignal.timeout(TIMEOUT_MS),
      });
    } catch {
      throw new ApiError('unavailable', MESSAGES['unavailable']!);
    }
    if (!response.ok) {
      throw await toError(response);
    }
    return response;
  }

  private async json<T>(response: Response): Promise<T> {
    try {
      return (await response.json()) as T;
    } catch {
      throw new ApiError('unavailable', MESSAGES['unavailable']!);
    }
  }

  private keep(tokens: Tokens) {
    this.accessToken = tokens.accessToken;
    this.options.storage.setItem(REFRESH_KEY, tokens.refreshToken);
  }

  private forget() {
    this.knownEntries.clear();
    this.accessToken = null;
    this.options.storage.removeItem(REFRESH_KEY);
  }

  private end() {
    this.forget();
    this.options.onSessionEnd?.();
  }
}

async function toError(response: Response): Promise<ApiError> {
  if (response.status >= 502 && response.status <= 504) {
    return new ApiError('unavailable', MESSAGES['unavailable']!);
  }
  const problem = (await response.json().catch(() => ({}))) as { code?: string; detail?: string };
  const code = problem.code ?? `http-${response.status}`;
  return new ApiError(code, MESSAGES[code] ?? problem.detail ?? 'Algo falló. Prueba otra vez.');
}
