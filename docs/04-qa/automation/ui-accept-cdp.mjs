/**
 * Chrome headless + CDP 公共库（G4/G5 UI 验收，零 npm 依赖）。
 */
import { spawn } from 'node:child_process';
import { setTimeout as sleep } from 'node:timers/promises';
import { mkdtempSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

export const CHROME =
  process.env.CHROME_PATH ||
  'C:\\Program Files\\Google\\Chrome\\Application\\chrome.exe';
export const BASE = (process.env.UI_BASE || 'http://127.0.0.1:5173').replace(
  /\/$/,
  ''
);
export const API = (process.env.API_BASE || 'http://127.0.0.1:8090/api').replace(
  /\/$/,
  ''
);
export const DEBUG_PORT = Number(process.env.CDP_PORT || 9333);
/** seed v1.2 平台/租户菜单副本节点数 */
export const MENU_NODES_EXPECT = Number(process.env.MENU_NODES_EXPECT || 63);

export const CREDS = {
  platform: { tenantCode: 'platform', username: 'admin', password: 'admin123' },
  a_admin: { tenantCode: 'tenantA', username: 'a_admin', password: 'Test@1234' },
  a_scope1: { tenantCode: 'tenantA', username: 'a_scope1', password: 'Test@1234' },
  a_min: { tenantCode: 'tenantA', username: 'a_min', password: 'Test@1234' },
  b_admin: { tenantCode: 'tenantB', username: 'b_admin', password: 'Test@1234' },
};

export class Cdp {
  constructor(ws) {
    this.ws = ws;
    this.seq = 0;
    this.pending = new Map();
    ws.addEventListener('message', (ev) => {
      const msg = JSON.parse(String(ev.data));
      if (msg.id && this.pending.has(msg.id)) {
        const { resolve, reject } = this.pending.get(msg.id);
        this.pending.delete(msg.id);
        if (msg.error) reject(new Error(msg.error.message || JSON.stringify(msg.error)));
        else resolve(msg.result);
      }
    });
  }

  static async connect(url) {
    const ws = new WebSocket(url);
    await new Promise((res, rej) => {
      ws.addEventListener('open', () => res(undefined), { once: true });
      ws.addEventListener('error', (e) => rej(e), { once: true });
    });
    return new Cdp(ws);
  }

  send(method, params = {}) {
    const id = ++this.seq;
    return new Promise((resolve, reject) => {
      this.pending.set(id, { resolve, reject });
      this.ws.send(JSON.stringify({ id, method, params }));
    });
  }

  async eval(expression) {
    const r = await this.send('Runtime.evaluate', {
      expression,
      awaitPromise: true,
      returnByValue: true,
    });
    if (r.exceptionDetails) {
      throw new Error(
        r.exceptionDetails.text ||
          JSON.stringify(r.exceptionDetails.exception?.description)
      );
    }
    return r.result?.value;
  }

  async navigate(url) {
    await this.send('Page.enable');
    await this.send('Page.navigate', { url });
    await sleep(700);
  }

  async reload() {
    await this.send('Page.reload', { ignoreCache: true });
    await sleep(1500);
  }

  close() {
    try {
      this.ws.close();
    } catch {
      /* ignore */
    }
  }
}

export async function getPageDebuggerUrl(port) {
  const list = await fetch(`http://127.0.0.1:${port}/json/list`).then((r) =>
    r.json()
  );
  const page = list.find((t) => t.type === 'page' && t.webSocketDebuggerUrl);
  if (!page) throw new Error('no CDP page target');
  return page.webSocketDebuggerUrl;
}

/** 启动 headless Chrome 并连接首个 page 目标。 */
export async function launchChrome() {
  const userDataDir =
    process.env.CDP_USER_DATA_DIR || mkdtempSync(join(tmpdir(), 'mt-ui-accept-'));
  const chrome = spawn(
    CHROME,
    [
      '--headless=new',
      `--remote-debugging-port=${DEBUG_PORT}`,
      `--user-data-dir=${userDataDir}`,
      '--remote-debugging-address=127.0.0.1',
      '--disable-gpu',
      '--no-sandbox',
      '--disable-dev-shm-usage',
      'about:blank',
    ],
    { stdio: 'ignore' }
  );
  await sleep(1000);
  const wsUrl = await getPageDebuggerUrl(DEBUG_PORT);
  const cdp = await Cdp.connect(wsUrl);
  return { chrome, cdp };
}

/**
 * 在登录页填写并提交（Element Plus 需触发 input 事件）。
 * @returns {Promise<string>} 登录后 pathname
 */
export async function login(cdp, { tenantCode, username, password }) {
  await cdp.navigate(`${BASE}/login`);
  await sleep(600);
  const ok = await cdp.eval(`(async () => {
    const form = document.querySelector('.login-form');
    if (!form) return { ok: false, reason: 'no .login-form' };
    const inputs = form.querySelectorAll('.el-input__inner');
    if (inputs.length < 3) return { ok: false, reason: 'inputs<' + inputs.length };
    const set = (el, v) => {
      el.focus();
      el.value = v;
      el.dispatchEvent(new Event('input', { bubbles: true }));
      el.dispatchEvent(new Event('change', { bubbles: true }));
    };
    set(inputs[0], ${JSON.stringify(tenantCode)});
    set(inputs[1], ${JSON.stringify(username)});
    set(inputs[2], ${JSON.stringify(password)});
    const btn = form.querySelector('.login-form__submit');
    if (!btn) return { ok: false, reason: 'no submit' };
    btn.click();
    return { ok: true };
  })()`);
  if (!ok?.ok) throw new Error(`login UI: ${ok?.reason}`);
  for (let i = 0; i < 48; i++) {
    const path = await cdp.eval('location.pathname');
    if (path && path !== '/login') return path;
    await sleep(250);
  }
  if ((await cdp.eval('location.pathname')) === '/login') {
    const err = await cdp.eval(
      `document.querySelector('.login-form__alert')?.textContent || ''`
    );
    throw new Error(`login failed on /login: ${err}`);
  }
  throw new Error('login timeout');
}

export async function routerPush(cdp, path) {
  await cdp.eval(`(async () => {
    const app = document.querySelector('#app').__vue_app__;
    const router = app.config.globalProperties.$router;
    await router.push(${JSON.stringify(path)});
  })()`);
  await sleep(900);
}

export async function pageSnapshot(cdp) {
  return cdp.eval(`(() => {
    const body = document.body?.innerText || '';
    return {
      path: location.pathname,
      href: location.href,
      is403: location.pathname.includes('/403'),
      is404: location.pathname.includes('404'),
      tableRows: document.querySelectorAll('.el-table__body tr.el-table__row').length,
      pager: !!document.querySelector('.el-pagination'),
      tabs: document.querySelectorAll('.el-tabs').length,
      alerts: [...document.querySelectorAll('.el-alert')].map(a => a.textContent?.trim()),
      messages: [...document.querySelectorAll('.el-message')].map(m => m.textContent?.trim()),
      bodySnippet: body.slice(0, 500),
    };
  })()`);
}

export async function countMenuNodesApi(cdp) {
  return cdp.eval(`(async () => {
    const r = await fetch('/api/system/menu/tree', { credentials: 'include' });
    const j = await r.json();
    const walk = (nodes) => {
      if (!Array.isArray(nodes)) return 0;
      return nodes.reduce((a, n) => a + 1 + walk(n.children), 0);
    };
    return { code: j.code, nodes: walk(j.data) };
  })()`);
}

export function writeUiReport(prefix, report, reportDir) {
  const dir = reportDir || join(process.cwd(), 'reports');
  const stamp = new Date().toISOString().replace(/[:.]/g, '').slice(0, 15);
  const out = join(dir, `${prefix}-${stamp}.json`);
  writeFileSync(out, JSON.stringify(report, null, 2), 'utf8');
  return out;
}