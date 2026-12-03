/** Los montos son texto: convertirlos a number perdería centavos (ADR-0014). */
const AMOUNT = /^\d{1,17}(\.\d{1,2})?$/;

/** Acepta coma o punto decimal. Devuelve null si no es un monto válido mayor que cero. */
export function parseAmount(text: string): string | null {
  const amount = text.trim().replace(',', '.');
  return AMOUNT.test(amount) && /[1-9]/.test(amount) ? amount : null;
}

/** Suma exacta: opera en centavos enteros, sin pasar por number. */
export function sumMoney(amounts: string[]): string {
  const cents = amounts.reduce((total, amount) => {
    const [whole = '0', decimals = ''] = amount.replace('-', '').split('.');
    const value = BigInt(whole + decimals.padEnd(2, '0'));
    return amount.startsWith('-') ? total - value : total + value;
  }, 0n);
  const digits = String(cents < 0n ? -cents : cents).padStart(3, '0');
  return `${cents < 0n ? '-' : ''}${digits.slice(0, -2)}.${digits.slice(-2)}`;
}

/** "-70000.50" se muestra como "-$70.000,50". */
export function formatMoney(amount: string): string {
  const negative = amount.startsWith('-');
  const [whole = '0', cents = ''] = amount.replace('-', '').split('.');
  const grouped = whole.replace(/\B(?=(\d{3})+$)/g, '.');
  return `${negative ? '-' : ''}$${grouped},${cents.padEnd(2, '0')}`;
}
