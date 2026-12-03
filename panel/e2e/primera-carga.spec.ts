import { readFileSync } from 'node:fs';
import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Cookie, type Page } from '@playwright/test';

const state = JSON.parse(readFileSync(process.env.DEMO_STATE ?? '', 'utf8')) as { admin: { email: string; password: string } };
const PANEL = process.env.DEMO_PANEL_URL ?? '';
// Empresa de la demo: los ficheros corren por orden alfabético y las empresas sembradas por visual.spec.ts aún no existen.
const COMPANY = 'Empresa A';
const NOT_RESPONDING = 'El lector OCR no responde: los escaneos esperan a que vuelva y se leerán entonces';

let cookies: Cookie[] = [];

test.beforeAll(async ({ browser }) => {
  const context = await browser.newContext();
  const page = await context.newPage();
  await page.goto(PANEL);
  await page.getByLabel('Correo').fill(state.admin.email);
  await page.getByLabel('Contraseña').fill(state.admin.password);
  await page.getByRole('button', { name: 'Entrar' }).click();
  await expect(page.getByRole('heading', { name: 'Grupo', exact: true })).toBeVisible();
  cookies = await context.cookies();
  await context.close();
});

const readingBatch = (read: number) => ({
  id: 'b1', companyId: 'c1', channel: 'COMMAND', state: 'READING', createdAt: '2026-12-03T10:00:00Z', uploaded: 2964, reading: 338, pending: 2964,
  read, failed: 0, awaitingReader: 338, alreadyThere: 0, discarded: 0, proposed: {}, unplaced: 0, toDecide: 0,
  warnings: [{ code: 'READER_NOT_RESPONDING', message: NOT_RESPONDING }],
});

// Respuestas fijas de la API, como openIntake en visual.spec.ts: no hay lote real en los datos de la demo.
async function openReadingBatch(page: Page, batch: () => unknown): Promise<void> {
  const replies: Record<string, unknown> = {
    '/intake-batches': { batches: [{ id: 'b1', state: 'READING', channel: 'COMMAND', createdAt: '2026-12-03T10:00:00Z' }] },
    '/project-candidates': { candidates: [] },
  };
  await page.route('**/intake-batches**', (route) => {
    const key = Object.keys(replies).find((k) => route.request().url().endsWith(k));
    return route.fulfill({ json: key ? replies[key] : batch() });
  });
  await page.context().addCookies(cookies);
  await page.goto(PANEL);
  await page.getByRole('button', { name: `Abrir ${COMPANY}`, exact: true }).click();
  await expect(page.getByRole('heading', { name: COMPANY, exact: true })).toBeVisible();
  await page.getByRole('link', { name: 'Primera carga' }).click();
}

async function expectAccessible(page: Page): Promise<void> {
  // Sin animaciones en curso: a mitad de una transición de color axe mide un contraste intermedio.
  await page.evaluate(() => Promise.allSettled(document.getAnimations().map((a) => a.finished)));
  const { violations } = await new AxeBuilder({ page }).analyze();
  expect(violations.filter((v) => v.impact === 'serious' || v.impact === 'critical')).toEqual([]);
}

test('readingMeterShowsProgressAndWaitingScans', async ({ page }) => {
  await openReadingBatch(page, () => readingBatch(2626));
  const meter = page.getByRole('region', { name: 'Lectura' });
  await expect(meter.getByRole('progressbar', { name: 'Documentos leídos' })).toHaveAttribute('value', '2626');
  await expect(meter.getByText('2626 de 2964 documentos leídos')).toBeVisible();
  await expect(meter.getByText('338 escaneos esperan al lector OCR')).toBeVisible();
  await expect(page.getByRole('region', { name: 'Avisos' }).getByText(NOT_RESPONDING)).toBeVisible();
  await expectAccessible(page);
});

test('readingMeterRefreshesItself', async ({ page }) => {
  let read = 2626;
  await openReadingBatch(page, () => readingBatch(read));
  await expect(page.getByText('2626 de 2964 documentos leídos')).toBeVisible();
  read = 2700;
  await expect(page.getByText('2700 de 2964 documentos leídos')).toBeVisible({ timeout: 15_000 });
});
