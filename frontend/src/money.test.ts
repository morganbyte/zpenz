import { expect, test } from 'vitest';
import { formatMoney, parseAmount, sumMoney } from './money';

test('muestra montos grandes sin perder centavos', () => {
  expect(formatMoney('12345678901234567.89')).toBe('$12.345.678.901.234.567,89');
  expect(formatMoney('-70000.5')).toBe('-$70.000,50');
  expect(formatMoney('0.00')).toBe('$0,00');
});

test('acepta solo montos válidos y mayores que cero', () => {
  expect(parseAmount(' 70000,50 ')).toBe('70000.50');
  for (const bad of ['', '0', '0.00', '-5', '1.234', '70.000,50', 'abc']) {
    expect(parseAmount(bad)).toBeNull();
  }
});

test('suma sin perder centavos', () => {
  expect(sumMoney([])).toBe('0.00');
  expect(sumMoney(['0.10', '0.20', '-1.00'])).toBe('-0.70');
  expect(sumMoney(['99999999999999999.99', '0.01'])).toBe('100000000000000000.00');
});
