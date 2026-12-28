/** Shared-origin session coordination for rotating refresh tokens.
 * Never borrow a new login's token pair to resume another account's request. */
export type TokenPair = {
  accessToken: string;
  refreshToken: string;
  tokenType?: string;
};
export type AuthSession = TokenPair & { sessionId: string; backend: string };
export const TOKEN_KEY = "relay.auth";
export const API_KEY = "relay.apiBase";
const LOCK_NAME = "relay.auth.session";
type Store = Pick<Storage, "getItem" | "setItem" | "removeItem">;
type Locks = Pick<LockManager, "request">;
const changed = () => new Error("Phiên đăng nhập đã thay đổi. Vui lòng đăng nhập lại.");
function validPair(value: unknown): value is TokenPair {
  if (!value || typeof value !== "object") return false;
  const v = value as TokenPair;
  return typeof v.accessToken === "string" && !!v.accessToken
    && typeof v.refreshToken === "string" && !!v.refreshToken;
}
function readRaw(store: Store): unknown {
  try { return JSON.parse(store.getItem(TOKEN_KEY) ?? "null"); } catch { return null; }
}
export function readStoredSession(store: Store): AuthSession | null {
  const v = readRaw(store);
  if (!validPair(v)) return null;
  const s = v as AuthSession;
  return typeof s.sessionId === "string" && !!s.sessionId && typeof s.backend === "string" && !!s.backend ? s : null;
}
export function sameSession(a: AuthSession | null, b: AuthSession | null): boolean {
  return !!a && !!b && a.sessionId === b.sessionId && a.backend === b.backend;
}
function id(): string {
  return Array.from(crypto.getRandomValues(new Uint8Array(16)), b => b.toString(16).padStart(2, "0")).join("");
}
export function createSession(pair: TokenPair, backend: string): AuthSession {
  if (!validPair(pair)) throw new Error("Máy chủ trả phiên đăng nhập không hợp lệ.");
  return { ...pair, backend, sessionId: id() };
}
export function saveSession(store: Store, session: AuthSession) {
  store.setItem(TOKEN_KEY, JSON.stringify(session));
  store.setItem(API_KEY, session.backend);
}
export async function withSessionLock<T>(locks: Locks | undefined, action: () => Promise<T> | T): Promise<T> {
  return locks ? await locks.request(LOCK_NAME, async () => action()) : await Promise.resolve().then(action);
}
export function initializeSession(store: Store, locks: Locks | undefined, backend: string): Promise<AuthSession | null> {
  return withSessionLock(locks, () => {
    const current = readStoredSession(store);
    if (current) return current;
    const legacy = readRaw(store);
    // Without a cross-tab lock, do not migrate an old rotating credential into a
    // session whose lineage cannot be coordinated. A fresh login is still possible.
    if (!locks || !validPair(legacy)) return null;
    const session = createSession(legacy, store.getItem(API_KEY) || backend);
    saveSession(store, session);
    return session;
  });
}
export async function rotateSession(store: Store, locks: Locks | undefined,
  expected: AuthSession, rotate: (latest: AuthSession) => Promise<TokenPair>): Promise<AuthSession> {
  if (!locks) throw new Error("Trình duyệt không hỗ trợ khóa phiên an toàn. Vui lòng đăng nhập lại.");
  return withSessionLock(locks, async () => {
    const latest = readStoredSession(store);
    if (!latest || !sameSession(latest, expected)) throw changed();
    // Another tab completed rotation while this request waited for the lock.
    if (latest.refreshToken !== expected.refreshToken) return latest;
    const pair = await rotate(latest);
    if (!validPair(pair)) throw new Error("Máy chủ trả phiên đăng nhập không hợp lệ.");
    const current = readStoredSession(store);
    if (!current || !sameSession(current, latest) || current.refreshToken !== latest.refreshToken) throw changed();
    const next = { ...pair, backend: latest.backend, sessionId: latest.sessionId };
    saveSession(store, next);
    return next;
  });
}
export async function removeSession(store: Store, locks: Locks | undefined, expected: AuthSession,
  revoke: (latest: AuthSession) => Promise<void>): Promise<void> {
  await withSessionLock(locks, async () => {
    const latest = readStoredSession(store);
    // A different tab chose another account; do not revoke/erase it.
    if (!latest || !sameSession(latest, expected)) return;
    store.removeItem(TOKEN_KEY);
    await revoke(latest);
  });
}
