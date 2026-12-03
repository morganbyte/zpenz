import { useCallback, useEffect, useState, type FormEvent, type ReactNode } from 'react';
import type { Account, AccountType, ActivityItem, Api, JournalEntry } from './api';
import { today, useLoad, useOperationKey, useSlow, useSubmit } from './hooks';
import { formatMoney, parseAmount, sumMoney } from './money';

const TYPES: Record<AccountType, string> = {
  ASSET: 'Dinero o bienes',
  LIABILITY: 'Deuda',
  INCOME: 'Ingreso',
  EXPENSE: 'Gasto',
  EQUITY: 'Capital',
};

/** Lo que tienes y lo que gastas crecen al recibir; los demás tipos crecen al salir dinero de ellos (ADR-0006). */
const growsOnReceive = (type: AccountType) => type === 'ASSET' || type === 'EXPENSE';

const MEANING: Record<AccountType, string> = {
  ASSET: 'lo que tienes',
  LIABILITY: 'lo que debes',
  INCOME: 'el total que has recibido',
  EXPENSE: 'el total que has gastado',
  EQUITY: 'tu capital registrado',
};

/** El orden en que se muestran los grupos de cuentas. */
const GROUPS: [AccountType, string][] = [
  ['ASSET', 'Lo que tienes'],
  ['LIABILITY', 'Lo que debes'],
  ['INCOME', 'Recibido'],
  ['EXPENSE', 'Gastado'],
  ['EQUITY', 'Capital'],
];

function effect(account: Account, receives: boolean) {
  const verb = growsOnReceive(account.type) === receives ? 'sube' : 'baja';
  return `«${account.name}» ${verb}: es ${MEANING[account.type]}.`;
}

const EVENTS: Record<ActivityItem['type'], string> = {
  ACCOUNT_CREATED: 'Creaste una cuenta',
  ENTRY_POSTED: 'Registraste un movimiento',
  ENTRY_REVERSED: 'Deshiciste un movimiento',
};

type Tab = 'accounts' | 'transfer' | 'activity';
type View = { name: Tab } | { name: 'account'; id: string };

export function App({ api }: { api: Api }) {
  const [signedIn, setSignedIn] = useState(api.hasSession());
  const [notice, setNotice] = useState<string | null>(null);
  useEffect(() => {
    api.onSessionEnd(() => {
      setNotice('Tu sesión terminó. Entra otra vez.');
      setSignedIn(false);
    });
  }, [api]);

  if (!signedIn) {
    return (
      <SignIn
        api={api}
        notice={notice}
        onDone={() => {
          setNotice(null);
          setSignedIn(true);
        }}
      />
    );
  }
  return (
    <Home
      api={api}
      onLeave={() => {
        setSignedIn(false);
        void api.logout();
      }}
    />
  );
}

function SignIn({ api, notice, onDone }: { api: Api; notice: string | null; onDone: () => void }) {
  const [creating, setCreating] = useState(false);
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const { busy, error, setError, submit } = useSubmit();
  const slow = useSlow(busy);

  const send = (event: FormEvent) => {
    event.preventDefault();
    if (creating && new TextEncoder().encode(password).length > 72) {
      setError('La contraseña es demasiado larga.');
      return;
    }
    void submit(async () => {
      if (creating) {
        await api.register(email, password);
        // Si entrar falla, el usuario ya existe: no hay que crearlo otra vez.
        setCreating(false);
      }
      await api.login(email, password);
      onDone();
    });
  };

  return (
    <main className="narrow">
      <h1 className="brand">zpenz</h1>
      <p className="muted">Tus cuentas claras: cada movimiento queda registrado.</p>
      {notice && <p className="notice">{notice}</p>}
      <form className="card" onSubmit={send}>
        <h2>{creating ? 'Crear usuario' : 'Entrar'}</h2>
        <Field label="Correo">
          <input type="email" required maxLength={254} autoComplete="email" value={email} onChange={(e) => setEmail(e.target.value)} />
        </Field>
        <Field label="Contraseña" hint={creating ? 'Mínimo 12 caracteres.' : undefined}>
          <input
            type="password"
            required
            minLength={creating ? 12 : undefined}
            maxLength={72}
            autoComplete={creating ? 'new-password' : 'current-password'}
            value={password}
            onChange={(e) => setPassword(e.target.value)}
          />
        </Field>
        <Failure message={error} />
        {slow && <Waking />}
        <button className="primary" disabled={busy}>{busy ? 'Espera…' : creating ? 'Crear usuario' : 'Entrar'}</button>
        <button
          type="button"
          className="link"
          disabled={busy}
          onClick={() => {
            setCreating(!creating);
            setError(null);
          }}
        >
          {creating ? 'Ya tengo usuario' : 'No tengo usuario: crear uno'}
        </button>
      </form>
    </main>
  );
}

function Home({ api, onLeave }: { api: Api; onLeave: () => void }) {
  const [view, setView] = useState<View>({ name: 'accounts' });
  const { data: accounts, error, reload } = useLoad(useCallback(() => api.accounts(), [api]));
  const tab = (name: Tab, label: string) => {
    const active = view.name === name || (name === 'accounts' && view.name === 'account');
    return (
      <button className={active ? 'tab active' : 'tab'} aria-current={active ? 'page' : undefined} onClick={() => setView({ name })}>
        {label}
      </button>
    );
  };
  const account = view.name === 'account' ? accounts?.find((a) => a.id === view.id) : undefined;

  return (
    <>
      <header>
        <span className="brand">zpenz</span>
        <nav>
          {tab('accounts', 'Cuentas')}
          {tab('transfer', 'Transferir')}
          {tab('activity', 'Actividad')}
        </nav>
        <button className="link" onClick={onLeave}>Salir</button>
      </header>
      <main>
        {view.name === 'activity' ? (
          <Activity api={api} accounts={accounts ?? []} />
        ) : (
          <>
            {error && <Failure message={error} onRetry={reload} />}
            {!accounts && !error && <Loading />}
            {accounts && view.name === 'accounts' && (
              <Accounts api={api} accounts={accounts} onOpen={(id) => setView({ name: 'account', id })} onChange={reload} />
            )}
            {accounts && view.name === 'transfer' && <Transfer api={api} accounts={accounts} onDone={reload} />}
            {account && <Entries key={account.id} api={api} account={account} onBack={() => setView({ name: 'accounts' })} onChange={reload} />}
          </>
        )}
      </main>
    </>
  );
}

function Accounts({ api, accounts, onOpen, onChange }: { api: Api; accounts: Account[]; onOpen: (id: string) => void; onChange: () => Promise<void> }) {
  const [name, setName] = useState('');
  const [type, setType] = useState<AccountType>('ASSET');
  const { busy, error, submit } = useSubmit();
  const operation = useOperationKey();

  const create = (event: FormEvent) => {
    event.preventDefault();
    const body = { name: name.trim(), type };
    if (!body.name) return;
    void submit(async () => {
      await api.createAccount(operation.keyFor(body), body);
      operation.done();
      setName('');
      await onChange();
    });
  };

  return (
    <>
      <h1>Cuentas</h1>
      {accounts.length === 0 && <p className="muted">Aún no tienes cuentas. Empieza con una de ingreso, como «Salario», y otra de dinero, como «Ahorros».</p>}
      {accounts.length > 0 && (
        <p className="total">{formatMoney(sumMoney(accounts.filter((a) => a.type === 'ASSET').map((a) => a.balance)))} <small className="muted">Total de lo que tienes</small></p>
      )}
      {GROUPS.map(([group, title]) => {
        const items = accounts.filter((a) => a.type === group);
        return items.length > 0 && (
          <section key={group} aria-label={title}>
            <h2>{title}</h2>
            <ul className="list">
              {items.map((a) => (
                <li key={a.id}>
                  <button className="row" onClick={() => onOpen(a.id)}>
                    <span><strong>{a.name}</strong><small>{TYPES[a.type]}</small></span>
                    <span className={a.balance.startsWith('-') ? 'money negative' : 'money'}>{formatMoney(a.balance)}</span>
                  </button>
                </li>
              ))}
            </ul>
          </section>
        );
      })}
      <form className="card" onSubmit={create}>
        <h2>Nueva cuenta</h2>
        <Field label="Nombre">
          <input required maxLength={100} value={name} onChange={(e) => setName(e.target.value)} />
        </Field>
        <Field label="Tipo">
          <select value={type} onChange={(e) => setType(e.target.value as AccountType)}>
            {Object.entries(TYPES).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
          </select>
        </Field>
        <Failure message={error} />
        <button className="primary" disabled={busy}>{busy ? 'Espera…' : 'Crear cuenta'}</button>
      </form>
    </>
  );
}

function Transfer({ api, accounts, onDone }: { api: Api; accounts: Account[]; onDone: () => Promise<void> }) {
  const [from, setFrom] = useState('');
  const [to, setTo] = useState('');
  const [amount, setAmount] = useState('');
  const [date, setDate] = useState(today());
  const [description, setDescription] = useState('');
  const [done, setDone] = useState<string | null>(null);
  const { busy, error, setError, submit } = useSubmit();
  const operation = useOperationKey();

  if (accounts.length < 2) {
    return <><h1>Transferir</h1><p className="muted">Necesitas al menos dos cuentas.</p></>;
  }

  const source = accounts.find((a) => a.id === from);
  const target = accounts.find((a) => a.id === to);
  // La API lo acepta, pero así no se revisa si el dinero alcanza.
  const direct = source?.type === 'INCOME' && target?.type === 'EXPENSE';

  const send = (event: FormEvent) => {
    event.preventDefault();
    setDone(null);
    if (direct) return;
    const valid = parseAmount(amount);
    if (!valid) {
      setError('Escribe un monto mayor que cero, sin puntos de miles. Ejemplo: 70000,50');
      return;
    }
    const body = { from, to, amount: valid, date, description: description.trim() };
    void submit(async () => {
      await api.transfer(operation.keyFor(body), body);
      operation.done();
      setDone(`Listo: transferiste ${formatMoney(valid)}.`);
      setAmount('');
      setDescription('');
      await onDone();
    });
  };
  const options = (except: string) =>
    accounts.filter((a) => a.id !== except).map((a) => <option key={a.id} value={a.id}>{a.name} ({TYPES[a.type]}) · {formatMoney(a.balance)}</option>);

  return (
    <>
      <h1>Transferir</h1>
      <p className="muted">Si recibiste dinero, sale de una cuenta de ingreso. Si gastaste, llega a una de gasto.</p>
      <form className="card" onSubmit={send}>
        <Field label="Desde">
          <select required value={from} onChange={(e) => setFrom(e.target.value)}><option value="">Elige una cuenta</option>{options(to)}</select>
        </Field>
        <Field label="Hacia">
          <select required value={to} onChange={(e) => setTo(e.target.value)}><option value="">Elige una cuenta</option>{options(from)}</select>
        </Field>
        {source && target && !direct && <p className="notice">{effect(source, false)} {effect(target, true)}</p>}
        {direct && <Failure message="No puedes pasar de un ingreso a un gasto directamente. Primero pásalo a una cuenta de dinero, como «Banco», y gasta desde ella." />}
        <Field label="Monto">
          <input required inputMode="decimal" placeholder="70000,50" value={amount} onChange={(e) => setAmount(e.target.value)} />
        </Field>
        <Field label="Fecha">
          <input type="date" required value={date} onChange={(e) => setDate(e.target.value)} />
        </Field>
        <Field label="Descripción">
          <input required maxLength={255} value={description} onChange={(e) => setDescription(e.target.value)} />
        </Field>
        <Failure message={error} />
        {done && <p className="notice" role="status">{done}</p>}
        <button className="primary" disabled={busy || direct}>{busy ? 'Espera…' : 'Transferir'}</button>
      </form>
    </>
  );
}

function Entries({ api, account, onBack, onChange }: { api: Api; account: Account; onBack: () => void; onChange: () => Promise<void> }) {
  const [more, setMore] = useState<{ items: JournalEntry[]; next?: string | null } | null>(null);
  const { data, error, reload } = useLoad(useCallback(() => api.entries(account.id), [api, account.id]));
  const page = useSubmit();
  const items = [...(data?.items ?? []), ...(more?.items ?? [])];
  const next = more ? more.next : data?.nextCursor;
  const reversed = new Set(items.map((e) => e.reversalOf).filter(Boolean));

  const refresh = async () => {
    setMore(null);
    await Promise.all([reload(), onChange()]);
  };
  const loadMore = () =>
    page.submit(async () => {
      const result = await api.entries(account.id, next!);
      setMore({ items: [...(more?.items ?? []), ...result.items], next: result.nextCursor });
    });

  return (
    <>
      <button className="link" onClick={onBack}>← Cuentas</button>
      <h1>{account.name}</h1>
      <p className="total">{formatMoney(account.balance)} <small className="muted">{TYPES[account.type]}</small></p>
      {error && <Failure message={error} onRetry={reload} />}
      {!data && !error && <Loading />}
      {data && items.length === 0 && <p className="muted">Aún no hay movimientos.</p>}
      <ul className="list">
        {items.map((entry) => (
          <Entry key={entry.id} api={api} entry={entry} account={account} reversed={reversed.has(entry.id)} onReversed={refresh} />
        ))}
      </ul>
      <Failure message={page.error} />
      {next && <button disabled={page.busy} onClick={loadMore}>{page.busy ? 'Espera…' : 'Ver más'}</button>}
    </>
  );
}

function Entry({ api, entry, account, reversed, onReversed }: { api: Api; entry: JournalEntry; account: Account; reversed: boolean; onReversed: () => Promise<void> }) {
  const [asking, setAsking] = useState(false);
  const { busy, error, submit } = useSubmit();
  const operation = useOperationKey();
  const increasing = growsOnReceive(account.type) ? 'DEBIT' : 'CREDIT';

  const undo = () =>
    submit(async () => {
      // Un reverso no puede tener fecha anterior al original.
      const date = entry.date > today() ? entry.date : today();
      const body = { date, description: `Reverso: ${entry.description}`.slice(0, 255) };
      await api.reverse(operation.keyFor({ id: entry.id, ...body }), entry.id, body);
      operation.done();
      setAsking(false);
      await onReversed();
    });

  return (
    <li className="entry">
      <div className="row">
        <span><strong>{entry.description}</strong><small>{entry.date}{entry.reversalOf ? ' · deshace otro movimiento' : ''}{reversed ? ' · deshecho' : ''}</small></span>
        <span>
          {entry.lines.filter((l) => l.accountId === account.id).map((line, i) => (
            <span key={i} className={line.side === increasing ? 'money positive' : 'money negative'}>
              {line.side === increasing ? '+' : '-'}{formatMoney(line.amount)}
            </span>
          ))}
        </span>
      </div>
      <Failure message={error} />
      {!entry.reversalOf && !reversed && (asking ? (
        <p className="confirm">
          Se registrará un movimiento contrario. El original no se borra.
          <button className="primary" disabled={busy} onClick={undo}>{busy ? 'Espera…' : 'Sí, deshacer'}</button>
          <button disabled={busy} onClick={() => setAsking(false)}>Cancelar</button>
        </p>
      ) : (
        <button className="link small" onClick={() => setAsking(true)}>Deshacer</button>
      ))}
    </li>
  );
}

/** Cada movimiento se pide aparte: se muestran pocos a la vez para no cargar la API. */
const ACTIVITY_STEP = 10;

function Activity({ api, accounts }: { api: Api; accounts: Account[] }) {
  const { data, error, reload } = useLoad(useCallback(() => api.activity(), [api]));
  const [shown, setShown] = useState(ACTIVITY_STEP);
  return (
    <>
      <h1>Actividad</h1>
      <p className="muted">Los últimos 30 días, hasta 50 eventos. Lo más nuevo puede tardar un poco en aparecer.</p>
      {error && <Failure message={error} onRetry={reload} />}
      {!data && !error && <Loading />}
      {data?.length === 0 && <p className="muted">Aún no hay actividad.</p>}
      <ul className="list">
        {data?.slice(0, shown).map((item) => (
          <li key={item.id} className="entry">
            {item.type === 'ACCOUNT_CREATED'
              ? <CreatedAccount item={item} account={accounts.find((a) => a.id === item.resourceId)} />
              : <Movement api={api} item={item} accounts={accounts} />}
          </li>
        ))}
      </ul>
      {data && data.length > shown && <button onClick={() => setShown(shown + ACTIVITY_STEP)}>Ver más</button>}{' '}
      {data && <button onClick={() => void reload()}>Actualizar</button>}
    </>
  );
}

const when = (item: ActivityItem) => new Date(item.occurredAt).toLocaleString('es-CO', { dateStyle: 'medium', timeStyle: 'short' });

function CreatedAccount({ item, account }: { item: ActivityItem; account?: Account }) {
  return (
    <div className="row">
      <span>
        <strong>{EVENTS[item.type]}</strong>
        {account && <span>{account.name} ({TYPES[account.type]})</span>}
        <small>{when(item)}</small>
      </span>
    </div>
  );
}

function Movement({ api, item, accounts }: { api: Api; item: ActivityItem; accounts: Account[] }) {
  const { data: entry, error, reload } = useLoad(useCallback(() => api.entry(item.resourceId), [api, item.resourceId]));
  const side = (wanted: 'DEBIT' | 'CREDIT') => entry?.lines.filter((l) => l.side === wanted) ?? [];
  const names = (wanted: 'DEBIT' | 'CREDIT') =>
    [...new Set(side(wanted).map((l) => accounts.find((a) => a.id === l.accountId)?.name ?? 'Otra cuenta'))].join(', ');
  return (
    <>
      <div className="row">
        <span>
          <strong>{EVENTS[item.type]}</strong>
          {entry && <span>{entry.description}</span>}
          {entry && <small>{names('CREDIT')} → {names('DEBIT')}</small>}
          <small>{when(item)}{entry && ` · fecha del movimiento: ${entry.date}`}</small>
        </span>
        {entry && <span className="money">{formatMoney(sumMoney(side('DEBIT').map((l) => l.amount)))}</span>}
      </div>
      {!entry && !error && <small>Cargando detalle…</small>}
      {error && <Failure message="No pudimos cargar el detalle." onRetry={reload} />}
    </>
  );
}

function Field({ label, hint, children }: { label: string; hint?: string; children: ReactNode }) {
  return <label>{label}{children}{hint && <small className="muted">{hint}</small>}</label>;
}

function Failure({ message, onRetry }: { message: string | null; onRetry?: () => Promise<void> }) {
  if (!message) return null;
  return <p className="error" role="alert">{message} {onRetry && <button onClick={() => void onRetry()}>Reintentar</button>}</p>;
}

function Loading() {
  const slow = useSlow(true);
  return slow ? <Waking /> : <p className="muted" role="status">Cargando…</p>;
}

function Waking() {
  return <p className="notice" role="status">El servidor está despertando. Puede tardar 2 o 3 minutos; no cierres la página.</p>;
}
