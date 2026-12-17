/**
 * G4 UI 手工验收 CDP 自动化（13 AC + 3 额外 + 3 回归 ≈ 19 场景）。
 * 用法：node ui-accept.mjs [all|AC-24-1|AC-34-4|...]
 * 前置：seed-test-data 已加载、vite :5173、后端 captcha 关。
 */
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';
import { setTimeout as sleep } from 'node:timers/promises';
import {
  BASE,
  CREDS,
  MENU_NODES_EXPECT,
  Cdp,
  countMenuNodesApi,
  launchChrome,
  login,
  pageSnapshot,
  routerPush,
  writeUiReport,
} from './ui-accept-cdp.mjs';

const __dir = dirname(fileURLToPath(import.meta.url));

const SCENARIOS = {};

function reg(id, fn) {
  SCENARIOS[id] = fn;
}

reg('AC-24-1', async (cdp) => {
  await login(cdp, CREDS.a_admin);
  await routerPush(cdp, '/system/user');
  const hasAdd = await cdp.eval(
    `!!document.querySelector('[data-perm="system:user:add"]')`
  );
  if (!hasAdd) return { pass: false, detail: 'missing data-perm system:user:add' };
  await cdp.eval(`document.querySelector('[data-perm="system:user:add"]').click()`);
  await sleep(500);
  const title = await cdp.eval(
    `document.querySelector('.el-dialog__title')?.textContent?.trim() || ''`
  );
  const pass = title.includes('新增') || title.includes('用户');
  return { pass, detail: { title } };
});

reg('AC-24-2', async (cdp) => {
  await login(cdp, CREDS.a_scope1);
  await routerPush(cdp, '/system/user');
  const perms = await cdp.eval(`(() => {
    const q = (p) => !!document.querySelector('[data-perm="' + p + '"]');
    return {
      query: q('system:user:query'),
      add: q('system:user:add'),
      resetPwd: q('system:user:resetPwd'),
      remove: q('system:user:remove'),
      total: document.querySelectorAll('[data-perm]').length,
    };
  })()`);
  await routerPush(cdp, '/demo/product');
  const demoAdd = await cdp.eval(
    `!!document.querySelector('[data-perm="demo:product:add"]')`
  );
  const pass =
    perms.query &&
    !perms.add &&
    !perms.resetPwd &&
    !perms.remove &&
    perms.total > 0 &&
    demoAdd;
  return { pass, detail: { perms, demoAdd } };
});

reg('AC-34-1', async (cdp) => {
  await login(cdp, CREDS.a_admin);
  await routerPush(cdp, '/system/user');
  await cdp.eval(`fetch('/api/auth/logout', { method: 'POST', credentials: 'include' })`);
  await cdp.eval(`location.href = '/system/user'`);
  await sleep(1200);
  const snap = await pageSnapshot(cdp);
  const pass =
    snap.path === '/login' &&
    (snap.href.includes('redirect=') ||
      snap.alerts.some((t) => t.includes('登录状态已失效') || t.includes('A0230')));
  return { pass, detail: snap };
});

reg('AC-34-2', async (cdp) => {
  await login(cdp, CREDS.a_scope1);
  await routerPush(cdp, '/system/user');
  const r = await cdp.eval(`(async () => {
    const res = await fetch('/api/system/user/1101/password', {
      method: 'PUT',
      credentials: 'include',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ password: 'Test@5678' }),
    });
    const j = await res.json();
    return { status: res.status, code: j.code, msg: j.msg, path: location.pathname };
  })()`);
  const snap = await pageSnapshot(cdp);
  const pass = r.code === 'A0301' && snap.path.includes('/system/user');
  return { pass, detail: { r, messages: snap.messages } };
});

reg('AC-34-3', async (cdp) => {
  await login(cdp, CREDS.platform);
  await routerPush(cdp, '/system/user');
  const r = await cdp.eval(`(async () => {
    const res = await fetch('/api/system/user/1101', { credentials: 'include' });
    const j = await res.json();
    return { status: res.status, code: j.code, msg: j.msg };
  })()`);
  await sleep(600);
  const dlg = await cdp.eval(`(() => {
    const t = document.querySelector('.el-message-box__title')?.textContent || '';
    const b = document.querySelector('.el-message-box__message')?.textContent || '';
    return { title: t, body: b, path: location.pathname };
  })()`);
  const pass =
    (r.code === 'A0302' || dlg.body.includes('租户') || dlg.title.includes('无权')) &&
    dlg.path.includes('/system/user');
  return { pass, detail: { r, dlg } };
});

reg('AC-34-4', async (cdp) => {
  await login(cdp, CREDS.a_admin);
  await routerPush(cdp, '/system/user');
  await cdp.reload();
  const snap = await pageSnapshot(cdp);
  const pass =
    snap.path === '/system/user' && !snap.is403 && !snap.is404 && snap.tableRows >= 1;
  return { pass, detail: snap };
});

reg('AC-F53-1', async (cdp) => {
  const cases = [
    { cred: CREDS.a_admin, expectPath: '/system/user' },
    { cred: CREDS.platform, expectPath: '/system/tenant' },
    { cred: CREDS.b_admin, expectPath: '/system/user' },
  ];
  const results = [];
  for (const c of cases) {
    const path = await login(cdp, c.cred);
    results.push({ user: c.cred.username, path, expect: c.expectPath });
    if (path !== c.expectPath && !path.startsWith(c.expectPath)) {
      return { pass: false, detail: results };
    }
    await cdp.navigate(`${BASE}/login`);
    await sleep(400);
  }
  return { pass: true, detail: results };
});

reg('AC-F53-2', async (cdp) => {
  await cdp.navigate(`${BASE}/login`);
  await sleep(500);
  await cdp.eval(`(async () => {
    const form = document.querySelector('.login-form');
    const inputs = form.querySelectorAll('.el-input__inner');
    const set = (el, v) => {
      el.value = v;
      el.dispatchEvent(new Event('input', { bubbles: true }));
    };
    set(inputs[0], 'tenantA');
    set(inputs[1], 'a_admin');
    set(inputs[2], 'wrong-password-xyz');
    form.querySelector('.login-form__submit').click();
  })()`);
  await sleep(1200);
  const snap = await pageSnapshot(cdp);
  const pass =
    snap.path === '/login' &&
    snap.alerts.some((t) => t.includes('账号或密码错误') || t.includes('A0233'));
  return { pass, detail: snap };
});

reg('AC-F55-1', async (cdp) => {
  await login(cdp, CREDS.platform);
  let snap = await pageSnapshot(cdp);
  await routerPush(cdp, '/system/tenant');
  snap = await pageSnapshot(cdp);
  const tenantOk = !snap.is403 && snap.tableRows >= 1 && snap.pager;

  await login(cdp, CREDS.a_admin);
  const pages = ['/system/user', '/system/role', '/system/menu', '/system/dept', '/profile'];
  const snaps = {};
  for (const p of pages) {
    await routerPush(cdp, p);
    snaps[p] = await pageSnapshot(cdp);
  }
  const menuNodes = await countMenuNodesApi(cdp);
  const menuRows = snaps['/system/menu']?.tableRows ?? 0;
  const pass =
    tenantOk &&
    pages.every((p) => !snaps[p].is403 && !snaps[p].is404) &&
    snaps['/profile']?.tabs >= 1 &&
    menuNodes.nodes === MENU_NODES_EXPECT &&
    menuRows === MENU_NODES_EXPECT;
  return { pass, detail: { tenantOk, menuNodes, menuRows, snaps } };
});

reg('AC-F55-2', async (cdp) => {
  await login(cdp, CREDS.a_admin);
  await routerPush(cdp, '/system/user');
  await cdp.eval(`(async () => {
    const app = document.querySelector('#app').__vue_app__;
    const pinia = app.config.globalProperties.$pinia;
    // 直接在列表页触发带不存在用户名的查询（模拟查询区）
    const inputs = document.querySelectorAll('.search-bar .el-input__inner');
    if (inputs[0]) {
      inputs[0].value = 'zzz_not_exist_ui_accept';
      inputs[0].dispatchEvent(new Event('input', { bubbles: true }));
    }
    const btn = [...document.querySelectorAll('button')].find(b => b.textContent?.includes('查询') || b.textContent?.includes('Search'));
    if (btn) btn.click();
  })()`);
  await sleep(1200);
  const snap = await pageSnapshot(cdp);
  const pass =
    snap.bodySnippet.includes('暂无数据') ||
    snap.bodySnippet.includes('暂无') ||
    snap.bodySnippet.includes('0 条');
  return { pass, detail: snap };
});

reg('AC-23-3', async (cdp) => {
  const path = await login(cdp, CREDS.a_min);
  const text = await cdp.eval(`document.body?.innerText || ''`);
  const pass =
    (path === '/no-menu' || path.includes('no-menu')) &&
    text.includes('当前账号未分配任何菜单权限，请联系管理员');
  return { pass, detail: { path, snippet: text.slice(0, 200) } };
});

reg('AC-23-5', async (cdp) => {
  await login(cdp, CREDS.a_admin);
  const meta = await cdp.eval(`(() => {
    const app = document.querySelector('#app').__vue_app__;
    const perm = app.config.globalProperties.$pinia._s.get('permission');
    const routes = perm?.routes || [];
    const flat = (arr, acc=[]) => {
      (arr||[]).forEach(n => { acc.push(n); if (n.children) flat(n.children, acc); });
      return acc;
    };
    const all = flat(routes);
    const p = all.find(r => String(r.menuId).endsWith('800') || r.path?.includes('profile'));
    const sidebar = [...document.querySelectorAll('.sidebar .el-menu-item, .sidebar .el-sub-menu__title')]
      .map(e => e.textContent?.trim()).filter(Boolean);
    return {
      hasProfileRoute: !!p,
      hidden: p?.meta?.hidden === true,
      sidebarHasProfile: sidebar.some(t => t.includes('个人中心') || t.includes('Profile')),
      sidebarCount: sidebar.length,
    };
  })()`);
  await routerPush(cdp, '/profile');
  const snap = await pageSnapshot(cdp);
  const pass = meta.hasProfileRoute && meta.hidden && !meta.sidebarHasProfile && snap.tabs >= 1;
  return { pass, detail: { meta, snap: snap.path } };
});

reg('AC-11-5', async (cdp) => {
  const suffix = `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 4)}`;
  const code = `tui_${suffix}`.slice(0, 20);
  const name = `UI验收_${suffix}`;
  await login(cdp, CREDS.platform);
  const created = await cdp.eval(`(async () => {
    const res = await fetch('/api/system/tenant', {
      method: 'POST',
      credentials: 'include',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ tenantCode: ${JSON.stringify(code)}, tenantName: ${JSON.stringify(name)}, status: '0' }),
    });
    const j = await res.json();
    return { status: res.status, code: j.code, tenantId: j.data?.tenantId, menuCopyCount: j.data?.menuCopyCount };
  })()`);
  if (created.code !== '00000') {
    return { pass: false, detail: { created, reason: 'create tenant failed' } };
  }
  const tid = created.tenantId;
  await cdp.eval(`(async () => {
    const res = await fetch('/api/auth/tenant/switch', {
      method: 'POST',
      credentials: 'include',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ tenantId: ${tid} }),
    });
    return res.json();
  })()`);
  await sleep(800);
  await routerPush(cdp, '/system/dept');
  await sleep(1000);
  const text = await cdp.eval(`document.body?.innerText || ''`);
  const pass = text.includes('暂无部门数据，请先新增部门');
  return {
    pass,
    detail: { created, menuExpect: MENU_NODES_EXPECT, bodyHasEmptyDept: pass },
  };
});

reg('REG-UI-01', async (cdp) => {
  await login(cdp, CREDS.a_scope1);
  const info = await cdp.eval(`(() => {
    const app = document.querySelector('#app').__vue_app__;
    const router = app.config.globalProperties.$router;
    const perm = app.config.globalProperties.$pinia._s.get('permission');
    const paths = router.getRoutes().map(r => r.path);
    const menus = (perm?.menus || []).map(m => m.path);
    const sidebar = [...document.querySelectorAll('.app-sidebar .el-menu-item, .app-sidebar .el-sub-menu')]
      .map(e => e.textContent?.trim())
      .filter(Boolean);
    return {
      menus,
      hasUser: paths.includes('/system/user'),
      hasProduct: paths.includes('/demo/product'),
      hasBadUser: paths.includes('/user'),
      sidebar,
    };
  })()`);
  const pass =
    info.hasUser &&
    info.hasProduct &&
    !info.hasBadUser &&
    info.menus.every((p) => p.startsWith('/')) &&
    info.menus.length >= 2;
  return { pass, detail: info };
});

reg('AC-34-4b', async (cdp) => {
  const sid = await cdp.eval(`(async () => {
    const res = await fetch('/api/auth/login', {
      method: 'POST',
      credentials: 'include',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        tenantCode: 'tenantA',
        username: 'a_admin',
        password: 'Test@1234',
      }),
    });
    const j = await res.json();
    return j.data?.sessionId;
  })()`);
  await cdp.navigate(`${BASE}/login`);
  await cdp.eval(`(async () => {
    document.cookie = 'MT_SID=' + ${JSON.stringify(sid)} + '; path=/';
    location.href = '/system/user';
  })()`);
  await sleep(1200);
  await cdp.reload();
  const snap = await pageSnapshot(cdp);
  const pass = snap.path === '/system/user' && !snap.is403 && snap.tableRows >= 1;
  return { pass, detail: snap };
});

reg('E1-P15', async (cdp) => {
  await login(cdp, CREDS.a_admin);
  await routerPush(cdp, '/profile');
  const original = await cdp.eval(`(async () => {
    const r = await fetch('/api/profile', { credentials: 'include' });
    const j = await r.json();
    return j.data?.nickname;
  })()`);
  const temp = `${original || 'A'}UI`;
  const saved = await cdp.eval(`(async () => {
    const r = await fetch('/api/profile', {
      method: 'PUT',
      credentials: 'include',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ nickname: ${JSON.stringify(temp)}, phone: null, email: null, gender: '0' }),
    });
    return r.json();
  })()`);
  await sleep(500);
  const restored = await cdp.eval(`(async () => {
    const r = await fetch('/api/profile', {
      method: 'PUT',
      credentials: 'include',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ nickname: ${JSON.stringify(original)}, phone: null, email: null, gender: '0' }),
    });
    return r.json();
  })()`);
  const pass = saved.code === '00000' && restored.code === '00000';
  return { pass, detail: { original, temp, saved: saved.code, restored: restored.code } };
});

reg('E3-tenant-switch', async (cdp) => {
  await login(cdp, CREDS.platform);
  const before = await cdp.eval(`(() => {
    const perm = document.querySelector('#app').__vue_app__.config.globalProperties.$pinia._s.get('permission');
    const tops = (perm?.menus || []).map(m => m.menuId);
    const user = document.querySelector('#app').__vue_app__.config.globalProperties.$pinia._s.get('user');
    return { tenantId: user?.currentTenantId, tops, sidebar: (perm?.menus || []).length };
  })()`);
  await cdp.eval(`(async () => {
    await fetch('/api/auth/tenant/switch', {
      method: 'POST',
      credentials: 'include',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ tenantId: 1 }),
    });
    location.reload();
  })()`);
  await sleep(2200);
  await routerPush(cdp, '/system/user');
  const after = await cdp.eval(`(() => {
    const perm = document.querySelector('#app').__vue_app__.config.globalProperties.$pinia._s.get('permission');
    const tops = (perm?.menus || []).map(m => m.menuId);
    const user = document.querySelector('#app').__vue_app__.config.globalProperties.$pinia._s.get('user');
    return { tenantId: user?.currentTenantId, tenantName: user?.tenantName, tops, sidebar: (perm?.menus || []).length };
  })()`);
  const snap = await pageSnapshot(cdp);
  const pass =
    before.tenantId === 0 &&
    after.tenantId === 1 &&
    after.tops.every((id) => id >= 10000) &&
    !snap.is403;
  return { pass, detail: { before, after } };
});

reg('E2-A0302-guide', async (cdp) => {
  const r = await SCENARIOS['AC-34-3'](cdp);
  return { ...r, detail: { ...r.detail, note: 'E2 与 AC-34-3 同链路' } };
});

reg('E4-force-logout', async (cdp) => {
  await login(cdp, CREDS.a_admin);
  await routerPush(cdp, '/monitor/session');
  const adminSnap = await pageSnapshot(cdp);
  const adminBtns = await cdp.eval(
    `document.querySelectorAll('[data-perm="monitor:session:forceLogout"], button').length`
  );
  await login(cdp, CREDS.a_scope1);
  await routerPush(cdp, '/monitor/session');
  const scopeSnap = await pageSnapshot(cdp);
  const pass =
    !adminSnap.is403 &&
    adminSnap.tableRows >= 1 &&
    (scopeSnap.is403 || scopeSnap.path.includes('/403'));
  return { pass, detail: { adminSnap: adminSnap.path, scopeSnap: scopeSnap.path, adminBtns } };
});

async function main() {
  const filter = process.argv[2] || 'all';
  const ids =
    filter === 'all'
      ? Object.keys(SCENARIOS)
      : filter.split(',').map((s) => s.trim());

  const report = {
    runAt: new Date().toISOString(),
    base: BASE,
    menuNodesExpect: MENU_NODES_EXPECT,
    filter,
    cases: [],
    pass: true,
  };

  const { chrome, cdp } = await launchChrome();
  try {
    for (const id of ids) {
      const fn = SCENARIOS[id];
      if (!fn) {
        report.cases.push({ id, pass: false, error: 'unknown scenario' });
        report.pass = false;
        continue;
      }
      try {
        await cdp.navigate(`${BASE}/login`);
        await sleep(300);
        const result = await fn(cdp);
        const row = { id, pass: !!result.pass, ...result };
        report.cases.push(row);
        if (!row.pass) report.pass = false;
        console.log(row.pass ? 'PASS' : 'FAIL', id, JSON.stringify(result.detail || {}).slice(0, 120));
      } catch (e) {
        report.cases.push({ id, pass: false, error: String(e.message || e) });
        report.pass = false;
        console.log('FAIL', id, e.message);
      }
    }
  } finally {
    cdp.close();
    chrome.kill('SIGTERM');
  }

  const out = writeUiReport('ui-accept', report, join(__dir, 'reports'));
  console.log(JSON.stringify({ pass: report.pass, reportFile: out, total: report.cases.length }, null, 2));
  process.exit(report.pass ? 0 : 1);
}

main().catch((e) => {
  console.error(e);
  process.exit(2);
});