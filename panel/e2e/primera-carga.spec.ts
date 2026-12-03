import { readFileSync } from 'node:fs';
import AxeBuilder from '@axe-core/playwright';
import { expect, test, type Cookie, type Page } from '@playwright/test';

const state = JSON.parse(readFileSync(process.env.DEMO_STATE ?? '', 'utf8')) as { admin: { email: string; password: string } };
const PANEL = process.env.DEMO_PANEL_URL ?? '';
const COMPANY = 'Empresa A';
const pad = (n: number): string => String(n).padStart(2, '0');
const candidates = Array.from({ length: 25 }, (_, i) => ({ name: `Comunidad ${pad(i + 1)}`, origin: 'IMPORTED', documentCount: 1, state: 'PROPOSED' }));
const batch = { id: 'b1', companyId: 'c1', channel: 'COMMAND', state: 'READING', createdAt: '2026-11-13T10:00:00Z',
  uploaded: 40, reading: 0, pending: 40, alreadyThere: 0, discarded: 0, proposed: {}, unplaced: 0, warnings: [] };

// Failed logins are rate-limited: log in once and share the cookies.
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

// Fixed API replies for the batch: the demo data has no real first load. Returns the decisions of every POST.
async function openCandidates(page: Page): Promise<unknown[][]> {
  const sent: unknown[][] = [];
  const replies: Record<string, unknown> = {
    '/intake-batches': { batches: [{ id: 'b1', state: 'READING', channel: 'COMMAND', createdAt: '2026-11-13T10:00:00Z' }] },
    '/project-candidates': { candidates },
  };
  await page.route('**/intake-batches**', (route) => {
    const request = route.request();
    if (request.method() === 'POST') {
      sent.push((request.postDataJSON() as { decisions: unknown[] }).decisions);
      return route.fulfill({ json: { candidates } });
    }
    const key = Object.keys(replies).find((k) => request.url().endsWith(k));
    return route.fulfill({ json: key ? replies[key] : batch });
  });
  await page.context().addCookies(cookies);
  await page.goto(PANEL);
  await page.getByRole('button', { name: `Abrir ${COMPANY}`, exact: true }).click();
  await expect(page.getByRole('heading', { name: COMPANY, exact: true })).toBeVisible();
  await page.getByRole('link', { name: 'Primera carga' }).click();
  await expect(page.getByRole('navigation', { name: 'Páginas de candidatos' })).toContainText('Página 1 de 3');
  return sent;
}

async function expectAccessible(page: Page): Promise<void> {
  // Sin animaciones en curso: a mitad de una transición de color axe mide un contraste intermedio.
  await page.evaluate(() => Promise.allSettled(document.getAnimations().map((a) => a.finished)));
  const { violations } = await new AxeBuilder({ page }).analyze();
  expect(violations.filter((v) => v.impact === 'serious' || v.impact === 'critical')).toEqual([]);
}

test('bulkAcceptOnThePagedCandidateList', async ({ page }) => {
  const sent = await openCandidates(page);
  await page.getByRole('checkbox', { name: 'Seleccionar todos (25 por decidir)' }).check();
  await expect(page.getByText('25 seleccionados', { exact: true })).toBeVisible();
  await page.getByRole('button', { name: 'Crear 25', exact: true }).click();
  await page.getByRole('dialog').getByRole('button', { name: 'Crear', exact: true }).click();
  await expect.poll(() => sent.map((decisions) => decisions.length)).toEqual([25]);
});

test('candidateListIsAccessible', async ({ page }) => {
  await openCandidates(page);
  await page.getByRole('checkbox', { name: 'Seleccionar Comunidad 01' }).check();
  await expect(page.getByText('1 seleccionados', { exact: true })).toBeVisible();
  await expectAccessible(page);
});
