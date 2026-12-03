import { useCallback, useEffect, useRef, useState } from 'react';

export const messageOf = (error: unknown) => (error instanceof Error ? error.message : 'Algo falló. Prueba otra vez.');

/** Carga datos al mostrar la pantalla. Una respuesta vieja nunca reemplaza a una más nueva. */
export function useLoad<T>(load: () => Promise<T>) {
  const [data, setData] = useState<T | null>(null);
  const [error, setError] = useState<string | null>(null);
  const latest = useRef(0);
  const reload = useCallback(async () => {
    const mine = ++latest.current;
    setError(null);
    try {
      const value = await load();
      if (mine === latest.current) setData(value);
    } catch (e) {
      if (mine === latest.current) setError(messageOf(e));
    }
  }, [load]);
  useEffect(() => {
    void reload();
    return () => {
      latest.current++;
    };
  }, [reload]);
  return { data, error, reload };
}

/** Envía un formulario: bloquea el botón mientras espera y muestra el error. */
export function useSubmit() {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const running = useRef(false);
  const submit = async (work: () => Promise<void>) => {
    if (running.current) return;
    running.current = true;
    setBusy(true);
    setError(null);
    try {
      await work();
    } catch (e) {
      setError(messageOf(e));
    } finally {
      running.current = false;
      setBusy(false);
    }
  };
  return { busy, error, setError, submit };
}

/** La misma operación conserva su clave hasta que se confirma; si cambian los datos, es otra. */
export function useOperationKey() {
  const current = useRef<{ body: string; key: string } | null>(null);
  return {
    keyFor(body: unknown) {
      const text = JSON.stringify(body);
      if (current.current?.body !== text) {
        current.current = { body: text, key: crypto.randomUUID() };
      }
      return current.current.key;
    },
    done() {
      current.current = null;
    },
  };
}

/** Verdadero si la espera pasa de unos segundos: la API puede estar despertando. */
export function useSlow(waiting: boolean, afterMs = 4000) {
  const [slow, setSlow] = useState(false);
  useEffect(() => {
    if (!waiting) return;
    const timer = setTimeout(() => setSlow(true), afterMs);
    return () => {
      clearTimeout(timer);
      setSlow(false);
    };
  }, [waiting, afterMs]);
  return slow;
}

/** La fecha de hoy donde está la persona, no en UTC. */
export function today(now = new Date()) {
  const two = (n: number) => String(n).padStart(2, '0');
  return `${now.getFullYear()}-${two(now.getMonth() + 1)}-${two(now.getDate())}`;
}
