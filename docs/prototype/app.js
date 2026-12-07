/* ============================================================
   Ops Agent · RBAC v1 原型 · 双壳共享脚本
   - 支持 URL ?role=PLATFORM_ADMIN|TENANT_ADMIN|DEPT_ADMIN|CONTRIBUTOR|VIEWER
   - 侧栏按角色渲染菜单
   - 页面通过 window.__SHELL__('chat'|'admin') 与 window.__PAGE_KEY__ 指定
   ============================================================ */

const ROLES = {
  PLATFORM_ADMIN: { label: '平台管理员', short: '平台', tenant: '平台控制台', dept: '全平台租户' },
  TENANT_ADMIN:   { label: '企业管理员', short: '企业', tenant: '星海科技', dept: '运维一部' },
  DEPT_ADMIN:     { label: '部门管理员', short: '部门', tenant: '星海科技', dept: '运维一部' },
  CONTRIBUTOR:    { label: '运维工程师', short: '成员', tenant: '星海科技', dept: '运维一部' },
  VIEWER:         { label: '只读成员',   short: '只读', tenant: '星海科技', dept: '运维一部' }
};

const ADMIN_NAV = [
  {
    group: '平台管理',
    items: [
      { file: 'tenants.html', key: 'tenants', label: '租户管理', icon: 'building', roles: ['PLATFORM_ADMIN'] }
    ]
  },
  {
    group: '组织与权限',
    items: [
      { file: 'depts.html', key: 'depts', label: '部门树', icon: 'tree', roles: ['TENANT_ADMIN', 'DEPT_ADMIN'] },
      { file: 'users.html', key: 'users', label: '用户管理', icon: 'users', roles: ['TENANT_ADMIN', 'DEPT_ADMIN'] },
      { file: 'roles.html', key: 'roles', label: '角色权限', icon: 'key', roles: ['TENANT_ADMIN'] }
    ]
  },
  {
    group: '监控运维',
    items: [
      { file: 'services.html', key: 'services', label: '服务管理', icon: 'server', roles: ['PLATFORM_ADMIN', 'TENANT_ADMIN', 'DEPT_ADMIN', 'CONTRIBUTOR', 'VIEWER'] },
      { file: 'alerts.html', key: 'alerts', label: '告警中心', icon: 'bell', badge: 3, roles: ['PLATFORM_ADMIN', 'TENANT_ADMIN', 'DEPT_ADMIN', 'CONTRIBUTOR', 'VIEWER'] },
      { file: 'recommendation-review.html', key: 'recommendations', label: '建议审核', icon: 'review', roles: ['PLATFORM_ADMIN', 'TENANT_ADMIN', 'DEPT_ADMIN'] },
      { file: 'executions.html', key: 'executions', label: '变更执行', icon: 'deploy', roles: ['PLATFORM_ADMIN', 'TENANT_ADMIN', 'DEPT_ADMIN'] }
    ]
  },
  {
    group: '知识库',
    items: [
      { file: 'knowledge.html', key: 'knowledge', label: '知识库', icon: 'book', roles: ['PLATFORM_ADMIN', 'TENANT_ADMIN', 'DEPT_ADMIN', 'CONTRIBUTOR', 'VIEWER'] },
      { file: 'review.html', key: 'review', label: '审核工作台', icon: 'check', badge: 2, roles: ['TENANT_ADMIN', 'DEPT_ADMIN'] }
    ]
  },
  {
    group: '系统设置',
    items: [
      { file: 'channels.html', key: 'channels', label: '通知渠道', icon: 'channel', roles: ['TENANT_ADMIN'] },
      { file: 'audit.html', key: 'audit', label: '审计日志', icon: 'shield', roles: ['PLATFORM_ADMIN', 'TENANT_ADMIN'] }
    ]
  }
];

const HISTORY = [
  { label: '今天', items: ['todo-service 响应慢排查', '支付网关 5xx 突增'] },
  { label: '昨天', items: ['order-db 连接池耗尽'] },
  { label: '更早', items: ['内存泄漏分析', 'MQ 消费堆积处置'] }
];

const ICONS = {
  chat: '<path d="M21 15a2 2 0 0 1-2 2H7l-4 4V5a2 2 0 0 1 2-2h14a2 2 0 0 1 2 2z"/>',
  server: '<rect x="2" y="2" width="20" height="8" rx="2"/><rect x="2" y="14" width="20" height="8" rx="2"/><line x1="6" y1="6" x2="6.01" y2="6"/><line x1="6" y1="18" x2="6.01" y2="18"/>',
  chart: '<line x1="18" y1="20" x2="18" y2="10"/><line x1="12" y1="20" x2="12" y2="4"/><line x1="6" y1="20" x2="6" y2="14"/>',
  book: '<path d="M4 19.5A2.5 2.5 0 0 1 6.5 17H20"/><path d="M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z"/>',
  shield: '<path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/>',
  users: '<path d="M17 21v-2a4 4 0 0 0-4-4H5a4 4 0 0 0-4 4v2"/><circle cx="9" cy="7" r="4"/><path d="M23 21v-2a4 4 0 0 0-3-3.87"/><path d="M16 3.13a4 4 0 0 1 0 7.75"/>',
  plus: '<line x1="12" y1="5" x2="12" y2="19"/><line x1="5" y1="12" x2="19" y2="12"/>',
  more: '<circle cx="5" cy="12" r="1.6"/><circle cx="12" cy="12" r="1.6"/><circle cx="19" cy="12" r="1.6"/>',
  user: '<path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"/><circle cx="12" cy="7" r="4"/>',
  logout: '<path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><polyline points="16 17 21 12 16 7"/><line x1="21" y1="12" x2="9" y2="12"/>',
  arrowRight: '<line x1="5" y1="12" x2="19" y2="12"/><polyline points="12 5 19 12 12 19"/>',
  back: '<line x1="19" y1="12" x2="5" y2="12"/><polyline points="12 19 5 12 12 5"/>',
  bell: '<path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9"/><path d="M13.73 21a2 2 0 0 1-3.46 0"/>',
  grid: '<rect x="3" y="3" width="7" height="7" rx="1.5"/><rect x="14" y="3" width="7" height="7" rx="1.5"/><rect x="3" y="14" width="7" height="7" rx="1.5"/><rect x="14" y="14" width="7" height="7" rx="1.5"/>',
  search: '<circle cx="11" cy="11" r="7"/><line x1="21" y1="21" x2="16.65" y2="16.65"/>',
  channel: '<path d="M22 2 11 13"/><path d="M22 2 15 22l-4-9-9-4 20-7z"/>',
  building: '<path d="M3 21h18M5 21V7l7-4 7 4v14"/><path d="M9 21v-6h6v6"/>',
  tree: '<rect x="3" y="4" width="7" height="7" rx="1"/><rect x="14" y="4" width="7" height="7" rx="1"/><rect x="8.5" y="15" width="7" height="6" rx="1"/><path d="M6.5 11v2h11v-2M12 13v2"/>',
  key: '<circle cx="7.5" cy="15.5" r="4.5"/><path d="M11 12 21 2M16 7l3 3M18 5l3 3"/>',
  check: '<path d="M9 11l3 3L22 4"/><path d="M21 12v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h11"/>',
  review: '<path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z"/><path d="M14 2v6h6"/><path d="m9 15 2 2 4-4"/>',
  deploy: '<path d="M4.5 16.5c-1.5 1.26-2 5-2 5s3.74-.5 5-2c.71-.84.7-2.13-.09-2.91a2.18 2.18 0 0 0-2.91-.09z"/><path d="m12 15-3-3a22 22 0 0 1 2-3.95A12.88 12.88 0 0 1 22 2c0 2.72-.78 7.5-6 11a22.35 22.35 0 0 1-4 2z"/><path d="M9 12H4s.55-3.03 2-4c1.62-1.08 5 0 5 0"/><path d="M12 15v5s3.03-.55 4-2c1.08-1.62 0-5 0-5"/>'
};

function svg(name) {
  return `<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">${ICONS[name] || ''}</svg>`;
}

function currentRole() {
  const r = new URLSearchParams(location.search).get('role');
  if (ROLES[r]) {
    sessionStorage.setItem('rbac_role', r);
    return r;
  }
  const saved = sessionStorage.getItem('rbac_role');
  return ROLES[saved] ? saved : 'TENANT_ADMIN';
}

function isPlatform() { return currentRole() === 'PLATFORM_ADMIN'; }

function canSee(item) {
  return !item.roles || item.roles.includes(currentRole());
}

function brand() {
  return `
  <div class="sb-brand">
    <div class="sb-logo">${svg('server')}</div>
    <div>
      <div class="sb-brand-name">Ops Agent</div>
      <div class="sb-brand-sub">多租户运维智能体</div>
    </div>
  </div>`;
}

function contextBox() {
  const r = ROLES[currentRole()];
  return `
  <div class="sb-context">
    <div class="t">${svg('building')}<span>${r.tenant}</span></div>
    <div class="d">${r.dept} · ${r.label}</div>
  </div>`;
}

function roleSwitch() {
  const opts = Object.entries(ROLES).map(([k, v]) =>
    `<option value="${k}" ${k === currentRole() ? 'selected' : ''}>${v.label}</option>`).join('');
  return `
  <div class="role-switch">
    <label>演示：切换当前角色</label>
    <select onchange="switchRole(this.value)">${opts}</select>
  </div>`;
}

function switchRole(role) {
  sessionStorage.setItem('rbac_role', role);
  const url = new URL(location.href);
  url.searchParams.set('role', role);
  location.href = url.toString();
}

function userArea() {
  const r = ROLES[currentRole()];
  return `
  <div class="sb-user" onclick="toggleUserMenu(event)">
    <div class="sb-avatar">${currentRole() === 'PLATFORM_ADMIN' ? 'P' : 'Z'}</div>
    <div style="min-width:0">
      <div class="sb-user-name">${currentRole() === 'PLATFORM_ADMIN' ? '平台运维' : '张伟'}</div>
      <div class="sb-user-role">${r.label} · ${r.dept}</div>
    </div>
    <span class="sb-more">${svg('more')}</span>
  </div>`;
}

/* 左下角用户菜单：个人信息 / 设置 / 退出登录 */
function injectUserMenu() {
  if (document.getElementById('userMenu')) return;
  const menu = document.createElement('div');
  menu.className = 'user-menu';
  menu.id = 'userMenu';
  menu.innerHTML = `
    <div class="user-menu-item" onclick="showProfile()">${svg('user')}个人信息</div>
    <div class="user-menu-item" onclick="goSettings()">${svg('grid')}设置</div>
    <div class="user-menu-item danger" onclick="doLogout()">${svg('logout')}退出登录</div>`;
  document.body.appendChild(menu);
  document.addEventListener('click', (e) => {
    if (!e.target.closest('.sb-user') && !e.target.closest('.user-menu')) closeUserMenu();
  });
}

function toggleUserMenu(e) {
  e.stopPropagation();
  const menu = document.getElementById('userMenu');
  if (!menu) return;
  const r = e.currentTarget.getBoundingClientRect();
  menu.style.left = r.left + 'px';
  menu.style.bottom = (window.innerHeight - r.top + 8) + 'px';
  menu.style.top = 'auto';
  menu.classList.toggle('show');
}

function closeUserMenu() {
  document.getElementById('userMenu')?.classList.remove('show');
}

function showProfile() {
  closeUserMenu();
  toast('原型示意：个人信息页（邮箱、部门、角色、登录方式）');
}

function goSettings() {
  closeUserMenu();
  const role = currentRole();
  if (role === 'PLATFORM_ADMIN') {
    location.href = 'tenants.html';
  } else if (role === 'TENANT_ADMIN') {
    location.href = 'channels.html';
  } else {
    toast('原型示意：个人设置（通知偏好、语言、时区）');
  }
}

function doLogout() {
  closeUserMenu();
  if (confirm('确认退出登录？')) location.href = 'login.html';
}

/* 平台管理员：右上角不展示企业/部门上下文 */
function applyPlatformContext() {
  if (currentRole() !== 'PLATFORM_ADMIN') return;
  document.querySelectorAll('.header-actions .pill').forEach(el => {
    const t = el.textContent.trim();
    if (t === '星海科技' || t === '运维一部') el.remove();
  });
}

function renderChatSidebar() {
  const historyHtml = HISTORY.map(g => `
    <div class="sb-label">${g.label}</div>
    <div class="sb-hist-group">
      ${g.items.map(t => `<a class="sb-hist-item" href="index.html" title="${t}">${t}</a>`).join('')}
    </div>`).join('');

  const adminEntry = `<a class="sb-admin-entry" href="admin-home.html" title="进入管理后台">
    ${svg('grid')}<span>管理后台</span><span style="margin-left:auto;opacity:.6">${svg('arrowRight')}</span>
  </a>`;

  return `
  <aside class="sidebar">
    ${brand()}
    ${contextBox()}
    <a class="sb-newchat" href="index.html">${svg('plus')}新建对话</a>
    <div class="sb-search">${svg('search')}<input placeholder="搜索历史对话" aria-label="搜索历史对话"></div>
    <nav class="sb-history">${historyHtml}</nav>
    <a class="sb-admin-entry" href="knowledge.html" title="查看知识库与文档详情原型">${svg('book')}<span>知识库</span></a>
    ${adminEntry}
    ${userArea()}
  </aside>`;
}

function renderAdminSidebar(active) {
  const groups = ADMIN_NAV.map(g => {
    const items = g.items.filter(canSee);
    if (!items.length) return '';
    return `
    <div class="sb-label">${g.group}</div>
    <div class="sb-nav">
      ${items.map(n => `
        <a class="sb-item ${n.key === active ? 'active' : ''}" href="${n.file}">
          ${svg(n.icon)}
          <span class="sb-text">${n.label}</span>
          ${n.badge ? `<span class="sb-badge">${n.badge}</span>` : ''}
        </a>`).join('')}
    </div>`;
  }).join('');

  return `
  <aside class="sidebar">
    <a class="sb-admin-entry" href="index.html">${svg('back')}<span>返回对话</span></a>
    ${brand()}
    ${contextBox()}
    ${roleSwitch()}
    <nav style="flex:1;overflow-y:auto;display:flex;flex-direction:column;gap:2px">${groups}</nav>
    ${userArea()}
  </aside>`;
}

function mountLayout() {
  const shell = window.__SHELL__ || 'admin';
  const key = window.__PAGE_KEY__ || '';
  const root = document.getElementById('app-root');
  const main = document.getElementById('main-root');
  if (!root || !main) return;
  root.classList.add('app');
  main.classList.add('main');
  root.insertAdjacentHTML('afterbegin', shell === 'chat' ? renderChatSidebar() : renderAdminSidebar(key));
  injectUserMenu();
  applyPlatformContext();
  bindTabs();
  bindModals();
}

/* 轻量 tabs：data-tab-group / data-tab / data-pane */
function bindTabs() {
  document.querySelectorAll('[data-tab-group]').forEach(group => {
    const name = group.getAttribute('data-tab-group');
    group.querySelectorAll('[data-tab]').forEach(tab => {
      tab.addEventListener('click', () => {
        group.querySelectorAll('[data-tab]').forEach(t => t.classList.remove('active'));
        tab.classList.add('active');
        const target = tab.getAttribute('data-tab');
        document.querySelectorAll(`[data-pane-group="${name}"]`).forEach(p => {
          p.style.display = p.getAttribute('data-pane') === target ? '' : 'none';
        });
      });
    });
  });
}

function openModal(id) {
  document.getElementById(id)?.classList.add('show');
  document.getElementById(id + 'Mask')?.classList.add('show');
}
function closeModal(id) {
  document.getElementById(id)?.classList.remove('show');
  document.getElementById(id + 'Mask')?.classList.remove('show');
}
function bindModals() {
  document.querySelectorAll('[data-close]').forEach(btn => {
    btn.addEventListener('click', () => closeModal(btn.getAttribute('data-close')));
  });
}
function toast(msg) { alert(msg); }

document.addEventListener('DOMContentLoaded', mountLayout);
