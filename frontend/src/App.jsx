import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import {
  apiRequest,
  clearTokens,
  connectPurchaseEvents,
  createPurchase,
  getAccessClaims,
  getCurrentUser,
  getPurchase,
  getPurchaseHistory,
  getUserSummary,
  getTokens,
  listPurchases,
  login,
  logout,
  register,
  runPurchaseAction,
} from './api.js';

const STATUS_FLOW = [
  { key: 'DRAFT', label: 'Черновик', short: 'Создана' },
  { key: 'SUBMITTED', label: 'На согласовании', short: 'Отправлена' },
  { key: 'APPROVED', label: 'Одобрена', short: 'Одобрена' },
  { key: 'ORDERED', label: 'Заказана', short: 'Заказана' },
  { key: 'COMPLETED', label: 'Получена', short: 'Получена' },
];

const STATUS_LABELS = Object.fromEntries(STATUS_FLOW.map((item) => [item.key, item.label]));

function isUuid(value) {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(String(value || ''));
}

function money(value) {
  return new Intl.NumberFormat('ru-KZ', {
    style: 'currency', currency: 'KZT', maximumFractionDigits: 2,
  }).format(Number(value || 0));
}

function dateTime(value) {
  if (!value) return '—';
  const parsed = new Date(value);
  if (Number.isNaN(parsed.getTime())) return value;
  return new Intl.DateTimeFormat('ru-RU', {
    day: '2-digit', month: 'short', year: 'numeric', hour: '2-digit', minute: '2-digit',
  }).format(parsed);
}

function nextActionFor(purchase, isManager, username, userId) {
  if (!purchase) return null;
  if (isManager) {
    if (purchase.status === 'SUBMITTED') return { key: 'approve', label: 'Одобрить заявку', description: 'Проверить бюджет и принять решение' };
    if (purchase.status === 'APPROVED') return { key: 'stock-confirmation', label: 'Подтвердить наличие', description: 'Перевести заявку в заказ' };
    if (purchase.status === 'ORDERED') return { key: 'delivery-confirmation', label: 'Подтвердить получение', description: 'Завершить процесс закупки' };
    return null;
  }
  const isOwner = purchase.createdBy === username || (userId && purchase.createdBy === userId);
  if (isOwner && purchase.status === 'DRAFT') {
    return { key: 'submit', label: 'Отправить на согласование', description: 'После отправки менеджер сможет рассмотреть заявку' };
  }
  return null;
}

function StatusBadge({ status }) {
  const className = `status-badge status-${String(status || 'draft').toLowerCase()}`;
  return <span className={className}>{STATUS_LABELS[status] || status || 'Неизвестно'}</span>;
}

function StatusTimeline({ status }) {
  const activeIndex = Math.max(0, STATUS_FLOW.findIndex((item) => item.key === status));
  return (
    <div className="timeline" aria-label={`Стадия заявки: ${STATUS_LABELS[status] || status}`}>
      {STATUS_FLOW.map((step, index) => {
        const done = index < activeIndex;
        const active = index === activeIndex;
        return (
          <div className={`timeline-step ${done ? 'is-done' : ''} ${active ? 'is-active' : ''}`} key={step.key}>
            <div className="timeline-track">
              <span className="timeline-dot">{done ? '✓' : index + 1}</span>
              {index < STATUS_FLOW.length - 1 && <span className="timeline-line" />}
            </div>
            <span className="timeline-label">{step.label}</span>
          </div>
        );
      })}
    </div>
  );
}

function Icon({ name }) {
  const paths = {
    grid: <><rect x="3" y="3" width="7" height="7" rx="1" /><rect x="14" y="3" width="7" height="7" rx="1" /><rect x="3" y="14" width="7" height="7" rx="1" /><rect x="14" y="14" width="7" height="7" rx="1" /></>,
    file: <><path d="M14 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V8z" /><path d="M14 2v6h6M8 13h8M8 17h8" /></>,
    inbox: <><path d="M4 4h16l2 10v5a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2v-5z" /><path d="M2 14h6l2 3h4l2-3h6" /></>,
    plus: <><path d="M12 5v14M5 12h14" /></>,
    logout: <><path d="M10 17l5-5-5-5M15 12H3" /><path d="M12 3h6a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-6" /></>,
    chevron: <path d="m9 18 6-6-6-6" />,
    search: <><circle cx="11" cy="11" r="7" /><path d="m20 20-4-4" /></>,
    close: <><path d="m18 6-12 12M6 6l12 12" /></>,
    arrow: <><path d="M5 12h14M13 6l6 6-6 6" /></>,
    clock: <><circle cx="12" cy="12" r="9" /><path d="M12 7v5l3 2" /></>,
    shield: <><path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z" /><path d="m9 12 2 2 4-4" /></>,
  };
  return <svg className="icon" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true">{paths[name] || paths.file}</svg>;
}

function AuthScreen({ onAuthenticated }) {
  const [mode, setMode] = useState('login');
  const [username, setUsername] = useState('');
  const [password, setPassword] = useState('');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState('');

  async function handleSubmit(event) {
    event.preventDefault();
    setError('');
    setBusy(true);
    try {
      if (mode === 'register') await register(username.trim(), password);
      else await login(username.trim(), password);
      const profile = await getCurrentUser();
      onAuthenticated(profile);
    } catch (err) {
      setError(errorText(err));
    } finally {
      setBusy(false);
    }
  }

  return (
    <main className="auth-page">
      <section className="auth-intro">
        <div className="brand brand-large"><span className="brand-mark">P</span><span>PROCURA</span></div>
        <div className="auth-intro-copy">
          <span className="eyebrow">PURCHASE MANAGEMENT</span>
          <h1>Закупки —<br />под контролем.</h1>
          <p>Единое пространство для заявок, согласований и отслеживания каждого этапа закупки.</p>
        </div>
        <div className="auth-intro-foot"><span className="tiny-line" /> Прозрачный процесс. Понятный статус.</div>
      </section>
      <section className="auth-panel-wrap">
        <div className="auth-panel">
          <div className="auth-panel-head">
            <span className="eyebrow">РАБОЧЕЕ ПРОСТРАНСТВО</span>
            <h2>{mode === 'login' ? 'С возвращением' : 'Создать аккаунт'}</h2>
            <p>{mode === 'login' ? 'Войдите, чтобы продолжить работу с заявками.' : 'Новая учётная запись получит роль обычного пользователя.'}</p>
          </div>
          <div className="auth-tabs">
            <button className={mode === 'login' ? 'active' : ''} onClick={() => { setMode('login'); setError(''); }}>Вход</button>
            <button className={mode === 'register' ? 'active' : ''} onClick={() => { setMode('register'); setError(''); }}>Регистрация</button>
          </div>
          <form onSubmit={handleSubmit} className="form-stack">
            <label className="field"><span>Имя пользователя</span><input autoComplete="username" value={username} onChange={(e) => setUsername(e.target.value)} minLength={3} maxLength={32} required placeholder="Например, islam" /></label>
            <label className="field"><span>Пароль</span><input type="password" autoComplete={mode === 'login' ? 'current-password' : 'new-password'} value={password} onChange={(e) => setPassword(e.target.value)} minLength={8} required placeholder="Не менее 8 символов" /></label>
            {error && <div className="alert alert-error" role="alert">{error}</div>}
            <button className="button button-primary button-wide" type="submit" disabled={busy}>{busy ? 'Проверяем…' : mode === 'login' ? 'Войти в систему' : 'Создать аккаунт'} <Icon name="arrow" /></button>
          </form>
          <div className="auth-note"><Icon name="shield" /> Доступ к действиям определяется серверной ролью аккаунта.</div>
        </div>
        <div className="auth-copyright">PROCURA <span>·</span> СИСТЕМА УПРАВЛЕНИЯ ЗАКУПКАМИ</div>
      </section>
    </main>
  );
}

function errorText(error) {
  const message = error?.message || 'Не удалось выполнить запрос.';
  const friendly = {
    UNAUTHENTICATED: 'Сессия завершилась. Войдите в систему снова.',
    FORBIDDEN: 'У этой учётной записи нет прав на это действие.',
    REGISTRATION_DISABLED: 'Регистрация новых пользователей отключена.',
    INVALID_TRANSITION: 'Это действие недоступно на текущем этапе заявки.',
    BUDGET_UNAVAILABLE: 'Сервис проверки бюджета временно недоступен. Статус заявки не изменён.',
    BUDGET_REJECTED: 'Проверка бюджета отклонила заявку.',
  };
  return friendly[message] || message;
}

function PurchaseCard({ purchase, isManager, username, userId, creatorLabel, onOpen, onAction, busy }) {
  const currentAction = nextActionFor(purchase, isManager, username, userId);
  return (
    <article className="purchase-card">
      <button className="purchase-card-main" onClick={() => onOpen(purchase)} aria-label={`Открыть заявку ${purchase.businessKey}`}>
        <div className="purchase-card-top">
          <span className="purchase-key">{purchase.businessKey}</span>
          <StatusBadge status={purchase.status} />
        </div>
        <h3>{purchase.title}</h3>
        <div className="purchase-meta">
          <span>{purchase.quantity} {purchase.quantity === 1 ? 'шт.' : 'шт.'}</span>
          <span className="meta-separator" />
          <span>{money(Number(purchase.price) * Number(purchase.quantity))}</span>
          {isManager && <><span className="meta-separator" /><span>Автор: {creatorLabel}</span></>}
        </div>
        <div className="card-timeline"><StatusTimeline status={purchase.status} /></div>
      </button>
      <div className="purchase-card-footer">
        <span className="unit-price">{money(purchase.price)} <small>/ шт.</small></span>
        <div className="card-actions">
          {currentAction && <button className="button button-small button-primary" disabled={busy} onClick={() => onAction(purchase, currentAction)}>{busy ? 'Обработка…' : currentAction.label}</button>}
          <button className="icon-button" onClick={() => onOpen(purchase)} aria-label="Открыть детали"><Icon name="chevron" /></button>
        </div>
      </div>
    </article>
  );
}

function PurchaseModal({ onClose, onCreate, busy }) {
  const [form, setForm] = useState(() => ({
    businessKey: `PR-${new Date().getFullYear()}-${String(Date.now()).slice(-6)}`,
    title: '', quantity: '1', price: '',
  }));
  const [error, setError] = useState('');
  const total = Number(form.quantity || 0) * Number(form.price || 0);

  function update(key, value) { setForm((old) => ({ ...old, [key]: value })); }
  async function submit(event) {
    event.preventDefault();
    setError('');
    try {
      await onCreate({
        businessKey: form.businessKey.trim(),
        title: form.title.trim(),
        quantity: Number(form.quantity),
        price: Number(form.price),
      });
    } catch (err) { setError(errorText(err)); }
  }

  return (
    <div className="modal-backdrop" onMouseDown={(event) => { if (event.target === event.currentTarget) onClose(); }}>
      <section className="modal" role="dialog" aria-modal="true" aria-labelledby="new-purchase-title">
        <div className="modal-head"><div><span className="eyebrow">НОВАЯ ЗАЯВКА</span><h2 id="new-purchase-title">Создать закупку</h2></div><button className="icon-button" onClick={onClose} aria-label="Закрыть"><Icon name="close" /></button></div>
        <form onSubmit={submit} className="form-stack">
          <label className="field"><span>Ключ заявки</span><input value={form.businessKey} onChange={(e) => update('businessKey', e.target.value)} required maxLength={80} /></label>
          <label className="field"><span>Наименование товара</span><input value={form.title} onChange={(e) => update('title', e.target.value)} required maxLength={120} placeholder="Например, рабочий ноутбук" /></label>
          <div className="form-grid">
            <label className="field"><span>Количество</span><input type="number" min="1" step="1" value={form.quantity} onChange={(e) => update('quantity', e.target.value)} required /></label>
            <label className="field"><span>Цена за единицу, ₸</span><input type="number" min="0.01" step="0.01" value={form.price} onChange={(e) => update('price', e.target.value)} required placeholder="250000" /></label>
          </div>
          <div className="total-row"><span>Общая сумма</span><strong>{money(total)}</strong></div>
          <div className="form-hint">После создания заявка получит статус «Черновик». Её можно отправить на согласование из карточки.</div>
          {error && <div className="alert alert-error" role="alert">{error}</div>}
          <div className="modal-actions"><button type="button" className="button button-secondary" onClick={onClose}>Отмена</button><button type="submit" className="button button-primary" disabled={busy}>{busy ? 'Создаём…' : 'Создать заявку'}</button></div>
        </form>
      </section>
    </div>
  );
}

function PurchaseDetails({ purchase, history, loadingHistory, isManager, username, userId, creatorLabel, onClose, onAction, busy }) {
  if (!purchase) return null;
  const action = nextActionFor(purchase, isManager, username, userId);
  return (
    <div className="drawer-backdrop" onMouseDown={(event) => { if (event.target === event.currentTarget) onClose(); }}>
      <aside className="details-drawer" role="dialog" aria-modal="true" aria-labelledby="purchase-details-title">
        <div className="drawer-head"><div><span className="eyebrow">КАРТОЧКА ЗАКУПКИ</span><div className="drawer-key">{purchase.businessKey}</div></div><button className="icon-button" onClick={onClose} aria-label="Закрыть"><Icon name="close" /></button></div>
        <div className="drawer-content">
          <StatusBadge status={purchase.status} />
          <h2 id="purchase-details-title" className="drawer-title">{purchase.title}</h2>
          <div className="detail-grid">
            <div><span>Количество</span><strong>{purchase.quantity} шт.</strong></div>
            <div><span>Цена за единицу</span><strong>{money(purchase.price)}</strong></div>
            <div><span>Общая сумма</span><strong>{money(Number(purchase.price) * Number(purchase.quantity))}</strong></div>
            <div><span>Создал</span><strong>{creatorLabel}</strong></div>
          </div>
          <section className="drawer-section"><div className="section-heading"><h3>Этап закупки</h3><span>Текущий статус</span></div><StatusTimeline status={purchase.status} /></section>
          <section className="drawer-section"><div className="section-heading"><h3>История изменений</h3><span>{history.length} событий</span></div>
            {loadingHistory ? <div className="inline-loading">Загружаем историю…</div> : history.length ? (
              <div className="history-list">{history.map((entry, index) => (
                <div className="history-item" key={`${entry.correlationId || index}-${index}`}>
                  <span className="history-dot" />
                  <div><strong>{entry.newStatus ? (STATUS_LABELS[entry.newStatus] || entry.newStatus) : 'Создана'}</strong><p>{entry.changeReason || 'Изменение статуса'} · {entry.changedBy || 'Система'}</p><time>{dateTime(entry.changedAt)}</time></div>
                </div>
              ))}</div>
            ) : <p className="muted-text">История пока пуста.</p>}
          </section>
          {action && <div className="drawer-action"><div><strong>{action.label}</strong><p>{action.description}</p></div><button className="button button-primary button-wide" disabled={busy} onClick={() => onAction(purchase, action)}>{busy ? 'Обработка…' : action.label}</button></div>}
        </div>
      </aside>
    </div>
  );
}

function EmptyState({ manager, queue }) {
  return (
    <div className="empty-state">
      <div className="empty-icon"><Icon name={queue ? 'inbox' : 'file'} /></div>
      <h3>{queue ? 'Очередь согласования пуста' : 'Заявок пока нет'}</h3>
      <p>{queue ? 'Все поступившие заявки уже рассмотрены. Новые появятся здесь после отправки пользователями.' : manager ? 'Создайте первую заявку или дождитесь заявок от пользователей.' : 'Создайте первую заявку на закупку — она появится в этом списке.'}</p>
    </div>
  );
}

function App() {
  const [user, setUser] = useState(null);
  const [booting, setBooting] = useState(true);
  const [items, setItems] = useState([]);
  const [creatorNames, setCreatorNames] = useState({});
  const creatorNamesRef = useRef(new Map());
  const [loadingItems, setLoadingItems] = useState(false);
  const [listError, setListError] = useState('');
  const [view, setView] = useState('queue');
  const [search, setSearch] = useState('');
  const [modalOpen, setModalOpen] = useState(false);
  const [creating, setCreating] = useState(false);
  const [busyId, setBusyId] = useState('');
  const [selected, setSelected] = useState(null);
  const [history, setHistory] = useState([]);
  const [loadingHistory, setLoadingHistory] = useState(false);
  const [toast, setToast] = useState(null);
  const [liveConnected, setLiveConnected] = useState(false);
  const selectedRef = useRef(selected);
  selectedRef.current = selected;
  const isManager = user?.authorities?.includes('ROLE_MANAGER') || false;
  const username = user?.username || 'Пользователь';
  const creatorLabel = (purchase) => creatorNames[purchase?.createdBy] || (isUuid(purchase?.createdBy) ? `ID ${purchase.createdBy.slice(0, 8)}` : purchase?.createdBy || 'Неизвестно');

  const notify = useCallback((message, type = 'success') => {
    setToast({ message, type });
    window.clearTimeout(notify.timer);
    notify.timer = window.setTimeout(() => setToast(null), 4200);
  }, []);

  const loadList = useCallback(async (managerMode = false) => {
    setLoadingItems(true);
    setListError('');
    try {
      const data = await listPurchases();
      if (!Array.isArray(data)) throw new Error('GET /api/v1/purchases должен возвращать JSON-массив заявок.');
      setItems(data);
      if (managerMode) {
        const ids = [...new Set(data.map((item) => item.createdBy).filter(isUuid))]
          .filter((id) => !creatorNamesRef.current.has(id))
          .slice(0, 40);
        const resolved = await Promise.all(ids.map(async (id) => {
          try {
            const summary = await getUserSummary(id);
            return [id, summary.username];
          } catch {
            return null;
          }
        }));
        for (const entry of resolved) {
          if (entry?.[1]) creatorNamesRef.current.set(entry[0], entry[1]);
        }
        setCreatorNames(Object.fromEntries(creatorNamesRef.current));
      }
    } catch (error) {
      setListError(errorText(error));
    } finally {
      setLoadingItems(false);
    }
  }, []);

  const acceptProfile = useCallback(async (profile) => {
    const claims = getAccessClaims();
    const enrichedProfile = { ...profile, userId: claims.user_id || null };
    setUser(enrichedProfile);
    setView(profile.authorities?.includes('ROLE_MANAGER') ? 'queue' : 'mine');
    await loadList(profile.authorities?.includes('ROLE_MANAGER') || false);
  }, [loadList]);

  useEffect(() => {
    let alive = true;
    const tokens = getTokens();
    if (!tokens.accessToken && !tokens.refreshToken) {
      setBooting(false);
      return () => { alive = false; };
    }
    getCurrentUser()
      .then(async (profile) => { if (alive) await acceptProfile(profile); })
      .catch(() => { clearTokens(); if (alive) setUser(null); })
      .finally(() => { if (alive) setBooting(false); });
    return () => { alive = false; };
  }, [acceptProfile]);

  useEffect(() => {
    if (!user) return undefined;

    const controller = new AbortController();
    let retryTimer = null;
    let retryDelay = 1000;
    let stopped = false;

    async function connect() {
      try {
        await connectPurchaseEvents({
          signal: controller.signal,
          onOpen: () => {
            if (!stopped) {
              retryDelay = 1000;
              setLiveConnected(true);
            }
          },
          onEvent: async (event) => {
            if (stopped) return;

            await loadList(isManager);

            const openPurchase = selectedRef.current;
            if (openPurchase?.id === event.purchaseId) {
              try {
                const [fresh, events] = await Promise.all([
                  getPurchase(event.purchaseId),
                  getPurchaseHistory(event.purchaseId),
                ]);
                if (!stopped) {
                  setSelected(fresh);
                  setHistory(Array.isArray(events) ? events : []);
                }
              } catch {
                // The next event or a manual open will load the latest details.
              }
            }

            if (event.changedBy && event.changedBy !== user.userId) {
              const status = STATUS_LABELS[event.status] || event.status;
              notify(`Заявка ${event.businessKey} обновлена: ${status}.`);
            }
          },
        });
      } catch (error) {
        if (!controller.signal.aborted) {
          console.warn('Purchase event stream disconnected:', error);
        }
      } finally {
        if (!controller.signal.aborted && !stopped) {
          setLiveConnected(false);
          retryTimer = window.setTimeout(connect, retryDelay);
          retryDelay = Math.min(retryDelay * 2, 10000);
        }
      }
    }

    connect();

    return () => {
      stopped = true;
      controller.abort();
      window.clearTimeout(retryTimer);
      setLiveConnected(false);
    };
  }, [user?.userId, isManager, loadList, notify]);

  const requesterItems = items;
  const pendingItems = useMemo(() => items.filter((item) => item.status === 'SUBMITTED'), [items]);
  const shownItems = useMemo(() => {
    let result = isManager && view === 'queue' ? pendingItems : requesterItems;
    const query = search.trim().toLowerCase();
    if (query) result = result.filter((item) => [item.title, item.businessKey, item.createdBy].some((value) => String(value || '').toLowerCase().includes(query)));
    return result;
  }, [isManager, view, pendingItems, requesterItems, search]);

  const stats = useMemo(() => ({
    total: items.length,
    submitted: items.filter((item) => item.status === 'SUBMITTED').length,
    active: items.filter((item) => ['APPROVED', 'ORDERED'].includes(item.status)).length,
    completed: items.filter((item) => item.status === 'COMPLETED').length,
  }), [items]);

  async function openDetails(item) {
    setSelected(item);
    setHistory([]);
    setLoadingHistory(true);
    try {
      const [fresh, events] = await Promise.all([getPurchase(item.id), getPurchaseHistory(item.id)]);
      setSelected(fresh);
      setHistory(Array.isArray(events) ? events : []);
    } catch (error) {
      notify(errorText(error), 'error');
    } finally {
      setLoadingHistory(false);
    }
  }

  async function handleCreate(payload) {
    setCreating(true);
    try {
      await createPurchase(payload);
      setModalOpen(false);
      await loadList(isManager);
      notify('Заявка создана. Она сохранена как черновик.');
    } catch (error) {
      throw error;
    } finally {
      setCreating(false);
    }
  }

  async function handleAction(purchase, action) {
    if (!purchase || !action) return;
    setBusyId(purchase.id);
    try {
      await runPurchaseAction(purchase.id, action.key);
      await loadList(isManager);
      if (selected?.id === purchase.id) {
        const [fresh, events] = await Promise.all([getPurchase(purchase.id), getPurchaseHistory(purchase.id)]);
        setSelected(fresh);
        setHistory(Array.isArray(events) ? events : []);
      }
      const messages = {
        submit: 'Заявка отправлена менеджеру на согласование.',
        approve: 'Заявка одобрена после проверки бюджета.',
        'stock-confirmation': 'Наличие товара подтверждено. Заявка переведена в заказ.',
        'delivery-confirmation': 'Получение подтверждено. Закупка завершена.',
      };
      notify(messages[action.key] || 'Статус заявки обновлён.');
    } catch (error) {
      notify(errorText(error), 'error');
    } finally {
      setBusyId('');
    }
  }

  async function handleLogout() {
    try { await logout(); } catch { clearTokens(); }
    setUser(null);
    setItems([]);
    setSelected(null);
    setCreatorNames({});
    creatorNamesRef.current.clear();
    notify('Вы вышли из системы.');
  }

  if (booting) return <div className="boot-screen"><div className="boot-mark">P</div><span>Подключаем рабочее пространство…</span></div>;
  if (!user) return <AuthScreen onAuthenticated={acceptProfile} />;

  const pageTitle = isManager ? (view === 'queue' ? 'Очередь согласования' : 'Все заявки') : 'Мои заявки';
  const pageDescription = isManager
    ? (view === 'queue' ? 'Заявки, ожидающие решения менеджера.' : 'Полный список заявок всех пользователей.')
    : 'Создавайте закупки и следите за их прохождением.';

  return (
    <div className="app-shell">
      <aside className="sidebar">
        <div className="brand"><span className="brand-mark">P</span><span>PROCURA</span></div>
        <div className="workspace-label">РАБОЧЕЕ ПРОСТРАНСТВО</div>
        <nav className="side-nav" aria-label="Основная навигация">
          <button className={`nav-item ${(!isManager || view === 'mine') ? 'active' : ''}`} onClick={() => setView(isManager ? 'all' : 'mine')}><Icon name="grid" /><span>{isManager ? 'Все заявки' : 'Мои заявки'}</span>{!isManager && <span className="nav-count">{items.length}</span>}</button>
          {isManager && <button className={`nav-item ${view === 'queue' ? 'active' : ''}`} onClick={() => setView('queue')}><Icon name="inbox" /><span>На согласовании</span>{stats.submitted > 0 && <span className="nav-count nav-count-alert">{stats.submitted}</span>}</button>}
        </nav>
        <div className="sidebar-bottom">
          <div className="sidebar-status"><span className={`online-dot ${liveConnected ? '' : 'offline'}`} /> {liveConnected ? 'Обновления в реальном времени' : 'Переподключаемся…'}</div>
          <div className="user-mini"><div className="avatar">{username.slice(0, 1).toUpperCase()}</div><div className="user-mini-copy"><strong>{username}</strong><span>{isManager ? 'Менеджер' : 'Пользователь'}</span></div><button className="logout-button" onClick={handleLogout} title="Выйти"><Icon name="logout" /></button></div>
        </div>
      </aside>

      <main className="main-area">
        <header className="topbar">
          <div className="breadcrumb"><span>Закупки</span><Icon name="chevron" /><strong>{pageTitle}</strong></div>
          <div className="topbar-right"><span className="role-pill">{isManager ? 'MANAGER' : 'REQUESTER'}</span><div className="avatar avatar-small">{username.slice(0, 1).toUpperCase()}</div></div>
        </header>
        <div className="page-content">
          <div className="page-heading">
            <div><span className="eyebrow">{isManager ? 'УПРАВЛЕНИЕ ПРОЦЕССОМ' : 'ЛИЧНЫЙ КАБИНЕТ'}</span><h1>{pageTitle}</h1><p>{pageDescription}</p></div>
            <button className="button button-primary create-button" onClick={() => setModalOpen(true)}><Icon name="plus" /> Новая заявка</button>
          </div>

          <section className="stats-grid" aria-label="Сводка по заявкам">
            <div className="stat-card"><span className="stat-label">Всего заявок</span><strong>{stats.total}</strong><span className="stat-caption">В доступном списке</span></div>
            <div className="stat-card stat-highlight"><span className="stat-label">На согласовании</span><strong>{stats.submitted}</strong><span className="stat-caption">Ожидают решения</span></div>
            <div className="stat-card"><span className="stat-label">В процессе</span><strong>{stats.active}</strong><span className="stat-caption">Одобрены или заказаны</span></div>
            <div className="stat-card"><span className="stat-label">Завершено</span><strong>{stats.completed}</strong><span className="stat-caption">Получены</span></div>
          </section>

          <section className="list-section">
            <div className="list-toolbar">
              <div><h2>{isManager && view === 'queue' ? 'Требуют вашего решения' : 'Список закупок'}</h2><span>{shownItems.length} {shownItems.length === 1 ? 'заявка' : 'заявок'}</span></div>
              <label className="search-box"><Icon name="search" /><input value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Поиск по заявке…" /></label>
            </div>

            {listError && <div className="alert alert-error list-error"><strong>Не удалось загрузить список заявок.</strong><span>{listError}</span><small>Для этого интерфейса нужен GET /api/v1/purchases. В комплекте есть серверный патч; примените его перед деплоем frontend.</small><button className="button button-secondary button-small" onClick={() => loadList(isManager)}>Повторить</button></div>}

            {loadingItems ? <div className="loading-list"><div className="spinner" /> Загружаем заявки…</div> : shownItems.length ? (
              <div className="purchase-grid">{shownItems.map((item) => <PurchaseCard key={item.id} purchase={item} isManager={isManager} username={username} userId={user?.userId} creatorLabel={creatorLabel(item)} onOpen={openDetails} onAction={handleAction} busy={busyId === item.id} />)}</div>
            ) : !listError ? <EmptyState manager={isManager} queue={isManager && view === 'queue'} /> : null}
          </section>
          <footer className="page-footer"><span>PROCURA · PURCHASE MANAGEMENT</span><span>Все действия фиксируются в истории заявки</span></footer>
        </div>
      </main>

      {modalOpen && <PurchaseModal onClose={() => setModalOpen(false)} onCreate={handleCreate} busy={creating} />}
      {selected && <PurchaseDetails purchase={selected} history={history} loadingHistory={loadingHistory} isManager={isManager} username={username} userId={user?.userId} creatorLabel={creatorLabel(selected)} onClose={() => setSelected(null)} onAction={handleAction} busy={busyId === selected.id} />}
      {toast && <div className={`toast ${toast.type === 'error' ? 'toast-error' : ''}`} role="status"><span className="toast-mark">{toast.type === 'error' ? '!' : '✓'}</span>{toast.message}<button onClick={() => setToast(null)} aria-label="Закрыть уведомление"><Icon name="close" /></button></div>}
    </div>
  );
}

export default App;
