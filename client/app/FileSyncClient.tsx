"use client";

import { ChangeEvent, DragEvent, FormEvent, useEffect, useMemo, useRef, useState } from "react";

import { GoogleAuthButton, type OpenBrowser } from "./GoogleAuthButton";
import { googleOAuth } from "./googleOAuth";
import { CloudFilesPanel, CloudView, useCloudCatalog } from "./CloudFilesPanel";
import { API_KEY, TOKEN_KEY, type AuthSession, type TokenPair, createSession, initializeSession, readStoredSession, removeSession, rotateSession, sameSession, saveSession, withSessionLock } from "./authSession";

import { plan, uploadMultipart, segments, type PartState } from "./multipart";

import { getDeviceId } from "./deviceIdentity";
function deviceIdForRequest() { return getDeviceId(localStorage, () => crypto.randomUUID()); }

type AuthTokens = AuthSession;
type DeviceSession = { sessionId:string; deviceId:string; expiry:string; lastUsed:string };
const DEFAULT_API_BASE = process.env.NEXT_PUBLIC_FILE_SYNC_API || "http://localhost:18080";

type UploadStatus = "ready" | "uploading" | "finishing" | "cancelling" | "completed" | "failed" | "cancelled";

type UploadItem = {
  id: string;
  file: File;
  folder: string;
  status: UploadStatus;
  progress: number;
  uploadedParts: number;
  totalParts: number;
  chunkSize?:number;
  parts?:PartState[];
  activeParts?:number;
  confirmedBytes?:number;
  uploadId?: string;
  checksum?: string;
  relativePath?: string;
  warning?: string;
  error?: string;
};

type ApiError = { code?: string; message?: string };

function formatBytes(bytes: number) {
  if (bytes === 0) return "0 B";
  const units = ["B", "KB", "MB", "GB"];
  const index = Math.min(Math.floor(Math.log(bytes) / Math.log(1024)), units.length - 1);
  return `${(bytes / 1024 ** index).toFixed(index === 0 ? 0 : 1)} ${units[index]}`;
}

function cleanApiBase(value: string) {
  return value.trim().replace(/\/+$/, "");
}

function statusLabel(status: UploadStatus) {
  return {
    ready: "Sẵn sàng",
    uploading: "Đang tải lên",
    finishing: "Đang xác minh",
    cancelling: "Đang hủy",
    completed: "Hoàn tất",
    failed: "Cần thử lại",
    cancelled: "Đã hủy",
  }[status];
}

export function FileSyncClient() {
  const [tokens, setTokens] = useState<AuthTokens | null>(null);
  const [apiBase, setApiBase] = useState(DEFAULT_API_BASE);
  const [authMode, setAuthMode] = useState<"login" | "register">("login");
  const [authBusy, setAuthBusy] = useState(false);
  const [authError, setAuthError] = useState("");
  const [username, setUsername] = useState("");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [sessionsOpen,setSessionsOpen]=useState(false);
  const [devices,setDevices]=useState<DeviceSession[]>([]);
  const [sessionsError,setSessionsError]=useState("");
  const [sessionsBusy,setSessionsBusy]=useState(false);
  const [linkOpen,setLinkOpen]=useState(false); const [linkPassword,setLinkPassword]=useState(""); const [linkStatus,setLinkStatus]=useState("");
  const [folder, setFolder] = useState("Documents");
  const [items, setItems] = useState<UploadItem[]>([]);
  const [dragging, setDragging] = useState(false);
  const [queueBusy, setQueueBusy] = useState(false);
  const [view, setView] = useState<CloudView | "uploads">("files");
  const [revision, setRevision] = useState(0);
  const activeRef = useRef(new Set<string>());
  const queueRef = useRef(false);
  const finishingRef = useRef(new Set<string>());
  const refreshRef = useRef<Promise<AuthTokens> | null>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const tokensRef = useRef<AuthTokens | null>(null);
  const cancelledRef = useRef(new Set<string>());

  useEffect(() => {
    let mounted = true;
    const clearLocal = () => {
      tokensRef.current = null;
      setTokens(null);
      setItems([]); setView("files"); cancelledRef.current.clear();
      setLinkOpen(false); setLinkPassword(""); setLinkStatus(""); setSessionsOpen(false);setDevices([]);
    };
    function storageChanged(event: StorageEvent) {
      if (event.key !== TOKEN_KEY && event.key !== null) return;
      const current = tokensRef.current;
      if (!current) return; // Never silently switch an open tab to a different account.
      const shared = readStoredSession(localStorage);
      if (sameSession(current, shared) && shared) {
        tokensRef.current = shared; setTokens(shared);
      } else clearLocal();
    }
    window.addEventListener("storage", storageChanged);
    void initializeSession(localStorage, navigator.locks, DEFAULT_API_BASE).then(saved => {
      if (!mounted) return;
      if (saved && !tokensRef.current) { tokensRef.current = saved; setTokens(saved); }
      const savedApi = saved?.backend || localStorage.getItem(API_KEY);
      if (savedApi) setApiBase(savedApi);
      deviceIdForRequest();
    }).catch(() => { if (mounted) setAuthError("Không thể khôi phục phiên đăng nhập. Vui lòng đăng nhập lại."); });
    return () => { mounted = false; window.removeEventListener("storage", storageChanged); };
  }, []);



  const totals = useMemo(() => {
    const completed = items.filter((item) => item.status === "completed");
    return {
      files: items.length,
      completed: completed.length,
      bytes: completed.reduce((sum, item) => sum + item.file.size, 0),
    };
  }, [items]);

  async function parseResponse<T>(response: Response): Promise<T> {
    if (response.ok) {
      if (response.status === 204) return undefined as T;
      return response.json() as Promise<T>;
    }
    if (response.status === 429) {
      const seconds = Number(response.headers.get("Retry-After"));
      throw new Error(seconds > 0 && Number.isFinite(seconds) ? `Quá nhiều yêu cầu. Thử lại sau ${Math.ceil(seconds)} giây.` : "Quá nhiều yêu cầu. Vui lòng thử lại sau.");
    }
    let error: ApiError = {};
    try {
      error = await response.json();
    } catch {
      // The fallback below keeps network/proxy errors understandable.
    }
    throw new Error(error.message || `Yêu cầu thất bại (${response.status})`);
  }

  async function stopRevokedSession(current:AuthSession){
    // Compare the original session lineage; never clear another account logged in in a different tab.
    if(!sameSession(tokensRef.current,current))return;
    await removeSession(localStorage,navigator.locks,current,async()=>{});
    if(sameSession(tokensRef.current,current)){
      tokensRef.current=null;setTokens(null);setItems([]);setAuthError("Phiên đã bị thu hồi hoặc tài khoản bị khóa. Đồng bộ đã dừng.");
    }
  }
  async function refreshAccessToken(current: AuthTokens) {
    let terminal=false;
    try{
      const refreshed = await rotateSession(localStorage, navigator.locks, current, async latest => {
        const response = await fetch(latest.backend + "/auth/refresh", {
          method: "POST", headers: { "Content-Type": "application/json", "X-Device-Id": deviceIdForRequest() },
          body: JSON.stringify({ refreshToken: latest.refreshToken }), redirect: "error",
        });
        if(response.status===401||response.status===403)terminal=true;
        return parseResponse<TokenPair>(response);
      });
      if (!sameSession(tokensRef.current, current)) throw new Error("Phiên đăng nhập đã thay đổi.");
      setTokens(refreshed);tokensRef.current=refreshed;return refreshed;
    }catch(error){if(terminal)await stopRevokedSession(current);throw error;}
  }

  async function apiFetch(path: string, init: RequestInit = {}, allowRefresh = true, expectedSession?: AuthSession) {
    const previous = tokensRef.current;
    const current = readStoredSession(localStorage);
    if (!previous || !current || !sameSession(previous, current) || (expectedSession && !sameSession(expectedSession, current))) throw new Error("Vui lòng đăng nhập lại.");
    tokensRef.current = current;
    const ensureCurrent = () => {
      if (!sameSession(current, tokensRef.current) || !sameSession(current, readStoredSession(localStorage))) {
        throw new Error("Phiên đăng nhập đã thay đổi.");
      }
    };
    const headers = new Headers(init.headers);
    if (!headers.has("X-Device-Id")) headers.set("X-Device-Id", deviceIdForRequest());
    headers.set("Authorization", (current.tokenType || "Bearer") + " " + current.accessToken);
    let response = await fetch(current.backend + path, { ...init, headers, redirect: "error" });
    ensureCurrent();
    if (response.status === 401 && allowRefresh) {
      const latest = readStoredSession(localStorage);
      if (!latest || !sameSession(latest, current)) throw new Error("Vui lòng đăng nhập lại.");
      if (latest.refreshToken === current.refreshToken && !refreshRef.current) {
        refreshRef.current = refreshAccessToken(current).finally(() => { refreshRef.current = null; });
      }
      const refreshed = latest.refreshToken !== current.refreshToken ? latest : await refreshRef.current!;
      ensureCurrent();
      if (!sameSession(refreshed, current)) throw new Error("Phiên đăng nhập đã thay đổi.");
      headers.set("Authorization", (refreshed.tokenType || "Bearer") + " " + refreshed.accessToken);
      response = await fetch(current.backend + path, { ...init, headers, redirect: "error" });
      ensureCurrent();
    }
    if(response.status===401){await stopRevokedSession(current);throw new Error("Phiên đã bị thu hồi.");}
    if(response.status===403){
      const reason=await response.clone().json().catch(()=>null);
      if(reason?.code==="ACCOUNT_LOCKED"){await stopRevokedSession(current);throw new Error("Tài khoản bị khóa.");}
    }
    return response;
  }

  const catalog = useCloudCatalog(apiFetch, tokens !== null, revision);
  function refreshCatalog() { setRevision((current) => current + 1); }
  function openUploads(destination?: string) { if (destination !== undefined) setFolder(destination); setView("uploads"); }

  async function handleAuth(event: FormEvent) {
    event.preventDefault();
    setAuthBusy(true);
    setAuthError("");
    const base = cleanApiBase(apiBase);
    try {
      const response = await fetch(`${base}/auth/${authMode}`, {
        method: "POST",
        headers: { "Content-Type": "application/json", "X-Device-Id": deviceIdForRequest() },
        body: JSON.stringify(
          authMode === "register" ? { username, email, password } : { username, password },
        ),
      });
      const auth = createSession(await parseResponse<TokenPair>(response), base);
      await withSessionLock(navigator.locks, () => saveSession(localStorage, auth));
      tokensRef.current = auth; setTokens(auth);
      setPassword(""); setView("files"); refreshCatalog();
    } catch (error) {
      setAuthError(error instanceof Error ? error.message : "Không thể kết nối đến máy chủ.");
    } finally {
      setAuthBusy(false);
    }
  }

  async function googleLogin(base:string,open:OpenBrowser,signal:AbortSignal){
    if(tokensRef.current||base!==cleanApiBase(apiBase))throw new Error("Phiên đăng nhập đã thay đổi.");
    setAuthBusy(true);setAuthError("");
    try {
      const response=await googleOAuth(base,"login",(path,body,signal)=>fetch(base+path,{method:"POST",headers:{"Content-Type":"application/json","X-Device-Id":deviceIdForRequest()},body:JSON.stringify(body),signal,redirect:"error",cache:"no-store"}),open,signal);
      const auth=createSession(await parseResponse<TokenPair>(response), base);
      if(signal.aborted||tokensRef.current||base!==cleanApiBase(apiBase))throw new Error("Phiên đăng nhập đã thay đổi.");
      await withSessionLock(navigator.locks,()=>{if(readStoredSession(localStorage))throw new Error("Phiên đăng nhập đã thay đổi.");saveSession(localStorage,auth);});
      tokensRef.current=auth;setTokens(auth);setPassword("");setView("files");refreshCatalog();
    }finally{setAuthBusy(false);}
  }

  async function googleLink(base:string,open:OpenBrowser,signal:AbortSignal){
    const expected=tokensRef.current;
    if(base!==cleanApiBase(apiBase)||!expected||!linkPassword)throw new Error("Hãy nhập mật khẩu hiện tại.");
    setLinkStatus("");
    const r=await googleOAuth(base,"link",(path,body,signal)=>{
      if(!sameSession(tokensRef.current,expected))throw new Error("Phiên đăng nhập đã thay đổi.");
      return apiFetch(path,{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(body),signal});
    },open,signal,linkPassword);
    await parseResponse(r);
    if(signal.aborted||!sameSession(tokensRef.current,expected))throw new Error("Phiên đăng nhập đã thay đổi.");
    setLinkPassword("");setLinkStatus("Đã liên kết Google, giữ nguyên tài khoản và dữ liệu.");
  }

  async function loadDevices(){
    const current=tokensRef.current;
    if(!current)return;
    setSessionsBusy(true);setSessionsError("");
    try {
      const result=await parseResponse<DeviceSession[]>(await apiFetch("/auth/sessions",{},true,current));
      if(sameSession(tokensRef.current,current)){setDevices(result);setSessionsOpen(true);}
    }catch(e){if(sameSession(tokensRef.current,current))setSessionsError(e instanceof Error?e.message:"Không thể tải danh sách thiết bị");}
    finally{setSessionsBusy(false);}
  }

  async function revokeDevice(deviceId?:string){
    if(activeRef.current.size || queueRef.current || sessionsBusy)return;
    const current=tokensRef.current;
    if(!current)return;
    if(!window.confirm(deviceId?"Đăng xuất thiết bị này?":"Đăng xuất tất cả thiết bị?"))return;
    setSessionsBusy(true);setSessionsError("");
    try{
      const path=deviceId?"/auth/logout-device":"/auth/logout-all";
      const response=await apiFetch(path,{method:"POST",...(deviceId?{headers:{"Content-Type":"application/json"},body:JSON.stringify({deviceId})}:{})},true,current);
      await parseResponse<void>(response);
      if(!sameSession(tokensRef.current,current))return;
      if(!deviceId||deviceId===deviceIdForRequest()){
        await removeSession(localStorage,navigator.locks,current,async()=>{});
        if(sameSession(tokensRef.current,current)){tokensRef.current=null;setTokens(null);setAuthMode("login");setItems([]);setView("files");setLinkOpen(false);setSessionsOpen(false);setDevices([]);}
      }else await loadDevices();
    }catch(e){if(sameSession(tokensRef.current,current))setSessionsError(e instanceof Error?e.message:"Không thể thu hồi phiên");}
    finally{setSessionsBusy(false);}
  }

  async function logout() {
    if (activeRef.current.size || queueRef.current) return;
    const current = tokensRef.current;
    setItems([]); setView("files"); cancelledRef.current.clear(); setLinkOpen(false);setLinkPassword("");setLinkStatus("");setSessionsOpen(false);setDevices([]);
    setTokens(null);setAuthMode("login");
    tokensRef.current = null;
    if (!current?.refreshToken) return;
    try {
      await removeSession(localStorage, navigator.locks, current, async latest => {
        await fetch(latest.backend + "/auth/logout", {
          method: "POST", headers: { "Content-Type": "application/json", "X-Device-Id": deviceIdForRequest() },
          body: JSON.stringify({ refreshToken: latest.refreshToken }), redirect: "error",
        });
      });
    } catch {
      // Local logout still succeeds when the API is offline.
    }
  }

  function addFiles(fileList: FileList | File[]) {
    const next = Array.from(fileList).map<UploadItem>((file) => ({
      id: crypto.randomUUID(),
      file,
      folder: folder.trim().replace(/^\/+|\/+$/g, ""),
      status: "ready",
      progress: 0,
      uploadedParts: 0,
      totalParts: plan(file.size).count,
      chunkSize: plan(file.size).chunk,
      parts: [],activeParts:0,confirmedBytes:0,
    }));
    setItems((current) => [...current, ...next]);
  }

  function handleFileInput(event: ChangeEvent<HTMLInputElement>) {
    if (event.target.files) addFiles(event.target.files);
    event.target.value = "";
  }

  function handleDrop(event: DragEvent<HTMLDivElement>) {
    event.preventDefault();
    setDragging(false);
    if (event.dataTransfer.files.length) addFiles(event.dataTransfer.files);
  }

  function patchItem(id: string, patch: Partial<UploadItem>) {
    setItems((current) => current.map((item) => (item.id === id ? { ...item, ...patch } : item)));
  }

  async function withRetry(operation: () => Promise<Response>, attempts = 3, cancelled=()=>false) {
    let lastError: unknown;
    for (let attempt = 1; attempt <= attempts; attempt += 1) {
      if(cancelled())throw new Error("UPLOAD_CANCELLED");
      try {
        const response = await operation();
        if (response.ok || response.status < 500) return response;
        lastError = new Error(`Máy chủ tạm thời lỗi (${response.status})`);
      } catch (error) {
        lastError = error;
      }
      if (attempt < attempts) await new Promise((resolve) => setTimeout(resolve, 700 * 2 ** attempt));
    }
    throw lastError instanceof Error ? lastError : new Error("Upload thất bại sau 3 lần thử.");
  }

  async function uploadOne(item: UploadItem, session = tokensRef.current) {
    if (!session || !sameSession(session, tokensRef.current)) return;
    const uploadFetch = (path: string, init?: RequestInit) => apiFetch(path, init, true, session);
    if (activeRef.current.has(item.id) || cancelledRef.current.has(item.id)) return;
    activeRef.current.add(item.id);
    patchItem(item.id, { status: "uploading", error: undefined,progress:0,uploadedParts:0,parts:[],activeParts:0,confirmedBytes:0 });
    let uploadId = item.uploadId;
    const remote = catalog.status === "connected" && uploadId ? catalog.files.find((file) => file.id === uploadId) : undefined;
    if (remote && ["COMPLETED", "AVAILABLE"].includes(remote.status)) {
      patchItem(item.id, { status: "completed", progress: 100, checksum: remote.checksum || undefined, relativePath: remote.relativePath,uploadedParts:item.totalParts,activeParts:0,confirmedBytes:item.file.size,parts:[] });
      activeRef.current.delete(item.id);
      return;
    }
    if (remote && ["ABORTED","FAILED","CHECKSUM_MISMATCH","CONFLICTED","DELETED"].includes(remote.status)) {
      uploadId = undefined;
      patchItem(item.id, { uploadId: undefined, progress: 0, uploadedParts: 0 });
    }
    try {
      if(item.totalParts>10000)throw new Error("File vượt quá giới hạn 10.000 part.");
      if (!uploadId) {
        const response = await uploadFetch("/files/uploads", {
          method: "POST",
          headers: {
            "Content-Type": "application/json",
            "X-Device-Id": deviceIdForRequest(),
          },
          body: JSON.stringify({
            path: item.folder,
            fileName: item.file.name,
            size: item.file.size,
            contentType: item.file.type || "application/octet-stream",
            checksum: null,
          }),
        });
        const initiated = await parseResponse<{ fileUploadId: string; relativePath?: string; warning?: string }>(response);
        uploadId = initiated.fileUploadId;
        patchItem(item.id, { uploadId, relativePath: initiated.relativePath, warning: initiated.warning || (initiated.relativePath && initiated.relativePath !== [item.folder, item.file.name].filter(Boolean).join("/") ? "Máy chủ đã điều chỉnh đường dẫn để tránh trùng tên." : undefined) });
      }

      const chunkSize=item.chunkSize??plan(item.file.size).chunk;
      const partNumbers=await uploadMultipart(item.file.size,chunkSize,item.totalParts,async(index)=>{
        const partNumber=index+1;
        const chunk=item.file.slice(index*chunkSize,Math.min((index+1)*chunkSize,item.file.size));
        const response=await withRetry(()=>uploadFetch("/files/uploads/"+uploadId+"/parts/"+partNumber,{
          method:"PUT",headers:{"Content-Type":"application/octet-stream"},body:chunk,
        }),3,()=>cancelledRef.current.has(item.id)||!sameSession(session,tokensRef.current));
        const result=await parseResponse<{partNumber?:number}>(response);
        if(result?.partNumber!==undefined&&result.partNumber!==partNumber)throw new Error("Máy chủ trả sai số part.");
      },p=>patchItem(item.id,{parts:p.states,uploadedParts:p.completed,activeParts:p.active,confirmedBytes:p.confirmedBytes,progress:p.percent}),
      ()=>cancelledRef.current.has(item.id)||!sameSession(session,tokensRef.current));

      if (cancelledRef.current.has(item.id)) throw new Error("UPLOAD_CANCELLED");
      finishingRef.current.add(item.id);
      patchItem(item.id, { status: "finishing" });
      const completedResponse = await uploadFetch(`/files/uploads/${uploadId}/complete`, {
        method: "POST",
        headers: { "Content-Type": "application/json", "X-Device-Id": deviceIdForRequest() },
        body: JSON.stringify({ partNumbers, expectedChecksum: null }),
      });
      const completed = await parseResponse<{ checksum: string; status?: string }>(completedResponse);
      if (completed.status && !["COMPLETED", "AVAILABLE"].includes(completed.status)) throw new Error(`Máy chủ trả về trạng thái ${completed.status}.`);
      patchItem(item.id, { status: "completed", progress: 100, checksum: completed.checksum,uploadedParts:item.totalParts,activeParts:0,confirmedBytes:item.file.size });
    } catch (error) {
      if (cancelledRef.current.has(item.id)) {
        try {
          if (uploadId) await parseResponse(await uploadFetch(`/files/uploads/${uploadId}/abort`, { method: "POST" }));
          patchItem(item.id, { status: "cancelled", error: undefined, uploadId: undefined,activeParts:0 });
        } catch (abortError) {
          patchItem(item.id, { status: "failed", error: "Không xác nhận được việc hủy trên máy chủ: " + (abortError instanceof Error ? abortError.message : "Lỗi kết nối.") });
        }
      } else {
        patchItem(item.id, { status: "failed", error: !sameSession(session,tokensRef.current)?"Phiên đăng nhập đã thay đổi; upload dừng.":error instanceof Error ? error.message : "Không thể tải file lên." });
      }
    } finally {
      activeRef.current.delete(item.id);
      finishingRef.current.delete(item.id);
      cancelledRef.current.delete(item.id);
      refreshCatalog();
    }
  }

  async function startQueue() {
    if (queueRef.current || activeRef.current.size) return;
    const session = tokensRef.current;
    if (!session) return;
    queueRef.current = true;
    setQueueBusy(true);
    const pending = items.filter((item) => item.status === "ready" || item.status === "failed");
    try { for (const item of pending) { if (!sameSession(session, tokensRef.current)) break; await uploadOne(item, session); } } finally { queueRef.current = false; setQueueBusy(false); }
  }

  async function cancelUpload(item: UploadItem) {
    if (finishingRef.current.has(item.id) || item.status === "finishing" || item.status === "cancelling") return;
    cancelledRef.current.add(item.id);
    if (activeRef.current.has(item.id)) {
      patchItem(item.id, { status: "cancelling", error: undefined });
      return;
    }
    patchItem(item.id, { status: "cancelling", error: undefined });
    try {
      if (item.uploadId) await parseResponse(await apiFetch(`/files/uploads/${item.uploadId}/abort`, { method: "POST" }));
      patchItem(item.id, { status: "cancelled", uploadId: undefined });
    } catch (error) {
      patchItem(item.id, { status: "failed", error: "Không xác nhận được hủy trên máy chủ: " + (error instanceof Error ? error.message : "Lỗi kết nối.") });
      cancelledRef.current.delete(item.id);
    } finally { refreshCatalog(); }
  }

  if (!tokens) {
    return (
      <main className="auth-shell">
        <section className="auth-story" aria-label="Giới thiệu Relay">
          <div className="brand-mark"><span>R</span> Relay</div>
          <div className="story-copy">
            <p className="eyebrow">FILE SYNC, WITHOUT THE FRICTION</p>
            <h1>File của bạn.<br />Luôn ở đúng nơi.</h1>
            <p>Upload theo từng phần, tự thử lại khi mạng chập chờn và theo dõi tiến trình trong một giao diện tập trung.</p>
          </div>
          <div className="story-metric"><strong>8 MB</strong><span>mỗi part · tối ưu cho mạng yếu</span></div>
        </section>

        <section className="auth-panel">
          <form className="auth-card" onSubmit={handleAuth}>
            <div className="mobile-brand">Relay</div>
            <p className="eyebrow">CHÀO MỪNG TRỞ LẠI</p>
            <h2>{authMode === "login" ? "Đăng nhập để đồng bộ" : "Tạo tài khoản mới"}</h2>
            <p className="muted">{authMode === "login" ? "Tiếp tục phiên làm việc của bạn." : "Bắt đầu lưu trữ file an toàn theo từng part."}</p>

            <label>Tên đăng nhập<input value={username} onChange={(e) => setUsername(e.target.value)} autoComplete="username" required placeholder="chinhnguyen" /></label>
            {authMode === "register" && <label>Email<input type="email" value={email} onChange={(e) => setEmail(e.target.value)} autoComplete="email" required placeholder="ban@example.com" /></label>}
            <label>Mật khẩu<input type="password" value={password} onChange={(e) => setPassword(e.target.value)} autoComplete={authMode === "login" ? "current-password" : "new-password"} required placeholder="Ít nhất 8 ký tự" /></label>
            <label className="server-field">API server<input value={apiBase} disabled={authBusy} onChange={(e) => setApiBase(e.target.value)} required aria-label="Địa chỉ API server" /></label>

            {authError && <div className="error-message" role="alert">{authError}</div>}
            <button className="primary-button auth-submit" disabled={authBusy}>{authBusy ? "Đang kết nối…" : authMode === "login" ? "Đăng nhập" : "Tạo tài khoản"}</button>
            <GoogleAuthButton base={cleanApiBase(apiBase)} disabled={authBusy} mode="login" onAuthorize={googleLogin} onError={setAuthError}/>
            <button type="button" className="text-button" onClick={() => { setAuthMode(authMode === "login" ? "register" : "login"); setAuthError(""); }}>
              {authMode === "login" ? "Chưa có tài khoản? Đăng ký" : "Đã có tài khoản? Đăng nhập"}
            </button>
          </form>
        </section>
      </main>
    );
  }

  return (
    <main className="app-shell">
      <aside className="sidebar">
        <div className="brand-mark"><span>R</span> Relay</div>
        <nav aria-label="Điều hướng chính">
          {([{ key: "files", icon: "▰", label: "File cloud" }, { key: "uploads", icon: "↑", label: "Tải lên" }, { key: "activity", icon: "◷", label: "Hoạt động" }, { key: "devices", icon: "▣", label: "Thiết bị" }] as const).map((tab) => <button key={tab.key} className={`nav-item ${view === tab.key ? "active" : ""}`} aria-current={view === tab.key ? "page" : undefined} onClick={() => setView(tab.key)}><span className="nav-icon">{tab.icon}</span>{tab.label}{tab.key === "uploads" && items.some((item) => ["ready","uploading","finishing","cancelling"].includes(item.status)) && <i className="nav-dot"/>}</button>)}
        </nav>
        <div className="sidebar-footer">
          <div className={`connection ${catalog.status}`}><i />{catalog.status === "connected" ? "API đã kết nối" : catalog.status === "error" ? "API chưa sẵn sàng" : "Đang kiểm tra API"}</div>
          <button className="text-button" type="button" onClick={()=>{setLinkOpen(v=>!v);setLinkPassword("");setLinkStatus("");}}>Tài khoản Google</button>
          {linkOpen&&<div className="google-link"><label>Mật khẩu hiện tại<input type="password" autoComplete="current-password" value={linkPassword} onChange={e=>setLinkPassword(e.target.value)}/></label><GoogleAuthButton base={cleanApiBase(apiBase)} disabled={!linkPassword} mode="link" onAuthorize={googleLink} onError={setLinkStatus}/>{linkStatus&&<p role="status">{linkStatus}</p>}</div>}
          <button className="text-button" disabled={sessionsBusy} type="button" onClick={()=>{if(sessionsOpen)setSessionsOpen(false);else void loadDevices();}}>Phiên đăng nhập</button>
          {sessionsOpen&&<div className="google-link">
            {devices.length===0&&<p>Không có phiên hoạt động.</p>}
            {devices.map(d=><div key={d.sessionId} style={{borderBottom:"1px solid var(--border)",padding:"6px 0",overflowWrap:"anywhere"}}>
              <small>{d.deviceId===deviceIdForRequest()?"Thiết bị này":d.deviceId}</small>
              <button className="text-button" disabled={sessionsBusy||queueBusy} onClick={()=>void revokeDevice(d.deviceId)}>Đăng xuất thiết bị</button>
            </div>)}
            <button className="text-button" disabled={sessionsBusy||queueBusy} onClick={()=>void revokeDevice()}>Đăng xuất tất cả thiết bị</button>
          </div>}
          {sessionsError&&<p role="alert">{sessionsError}</p>}
          <button className="logout-button" onClick={logout} disabled={queueBusy || items.some((item) => ["uploading","finishing","cancelling"].includes(item.status))}>Đăng xuất <span>→</span></button>
        </div>
      </aside>

      <section className="workspace">
        <header className="topbar">
          <div><p className="eyebrow">KHÔNG GIAN CỦA BẠN</p><h1>{{ files: "File cloud", uploads: "Tải file lên", activity: "Hoạt động", devices: "Thiết bị" }[view]}</h1></div>
          <div className="avatar" title={username || "Tài khoản"}>{(username || "U").slice(0, 2).toUpperCase()}</div>
        </header>

        {view !== "uploads" ? <CloudFilesPanel key={view} view={view} files={catalog.files} status={catalog.status} error={catalog.error} apiFetch={apiFetch} refresh={refreshCatalog} openUploads={openUploads} pendingUploads={items.filter((item) => ["ready","uploading","finishing","cancelling"].includes(item.status)).length} uploadErrors={items.filter((item) => item.status === "failed").length} /> : <>
        <section className="stats-row" aria-label="Tổng quan upload">
          <div className="stat"><span>Trong hàng đợi</span><strong>{totals.files}</strong></div>
          <div className="stat"><span>Đã hoàn tất</span><strong>{totals.completed}</strong></div>
          <div className="stat wide"><span>Dữ liệu đã tải lên</span><strong>{formatBytes(totals.bytes)}</strong></div>
        </section>

        <section className="upload-card">
          <div className="section-heading"><div><p className="eyebrow">THÊM FILE MỚI</p><h2>Thả file vào đây</h2></div><span className="chunk-pill">Part 8 MiB+ · tối đa 4 luồng</span></div>
          <div
            className={`dropzone ${dragging ? "dragging" : ""}`}
            onDragOver={(event) => { event.preventDefault(); setDragging(true); }}
            onDragLeave={() => setDragging(false)}
            onDrop={handleDrop}
            onClick={() => inputRef.current?.click()}
            role="button"
            tabIndex={0}
            onKeyDown={(event) => { if (event.key === "Enter" || event.key === " ") inputRef.current?.click(); }}
          >
            <input ref={inputRef} type="file" multiple hidden onChange={handleFileInput} />
            <div className="upload-glyph">↑</div>
            <strong>Kéo thả file hoặc <u>chọn từ máy</u></strong>
            <span>File lớn được chia part và truyền song song tối đa 4 luồng; từng phần có trạng thái riêng.</span>
          </div>
          <div className="folder-row">
            <label>Thư mục đích<input value={folder} onChange={(e) => setFolder(e.target.value)} placeholder="Documents/Projects" /></label>
            <button className="primary-button" onClick={startQueue} disabled={queueBusy || items.some((item) => ["uploading","finishing","cancelling"].includes(item.status)) || !items.some((item) => item.status === "ready" || item.status === "failed")}>
              {queueBusy ? "Đang xử lý…" : "Bắt đầu tải lên"}
            </button>
          </div>
        </section>

        <section className="queue-card" id="activity">
          <div className="section-heading"><div><p className="eyebrow">PHIÊN HIỆN TẠI</p><h2>Hàng đợi tải lên</h2></div>{items.length > 0 && <button className="text-button" disabled={queueBusy} onClick={() => setItems((current) => current.filter((item) => ["ready","uploading","finishing","cancelling"].includes(item.status)))}>Dọn file đã xử lý</button>}</div>
          {items.length === 0 ? (
            <div className="empty-state"><span>01</span><p>Chưa có file trong phiên này.<br />Chọn file để bắt đầu.</p></div>
          ) : (
            <div className="file-list">
              {items.map((item) => (
                <article className="file-row" key={item.id}>
                  <div className="file-type">{item.file.name.split(".").pop()?.slice(0, 4).toUpperCase() || "FILE"}</div>
                  <div className="file-main">
                    <div className="file-title"><strong title={item.file.name}>{item.file.name}</strong><span>{formatBytes(item.file.size)} · {item.folder || "Thư mục gốc"}</span></div>
                    {item.totalParts>1?<div className="multipart-track" role="progressbar" aria-label="Tiến độ part" aria-valuenow={item.progress} aria-valuemin={0} aria-valuemax={100}>{segments(item.parts||[],item.totalParts).map(seg=><span key={seg.from} className={seg.failed?"part failed":seg.active?"part active":"part"} style={{flexGrow:seg.size}} title={"Part "+seg.from+(seg.to===seg.from?"":"–"+seg.to)+": "+seg.done+" hoàn tất, "+seg.active+" đang tải"}><i style={{width:(item.status==="completed"?100:seg.ratio*100)+"%"}}/></span>)}</div>:<div className="progress-track"><i style={{width:item.progress+"%"}} className={item.status}/></div>}
                    <div className="file-meta"><span className={`status ${item.status}`}>{statusLabel(item.status)}</span><span>{item.uploadedParts}/{item.totalParts} part{item.activeParts? " · "+item.activeParts+" luồng đang tải":""}{item.confirmedBytes!==undefined?" · "+formatBytes(item.confirmedBytes)+"/"+formatBytes(item.file.size)+" xác nhận":""}</span><b>{item.progress}%</b></div>
                    {item.relativePath && <p className="checksum" title={item.relativePath}>Cloud: {item.relativePath}</p>}
                    {item.warning && <p className="notice">{item.warning}</p>}
                    {item.error && <p className="row-error">{item.error}</p>}
                    {item.checksum && <p className="checksum" title={item.checksum}>{item.checksum}</p>}
                  </div>
                  <div className="row-actions">
                    {(item.status === "ready" || item.status === "failed") && <button disabled={queueBusy} onClick={() => uploadOne(item)} aria-label={`Tải lên hoặc thử lại ${item.file.name}`}>{item.status === "failed" ? "↻" : "↑"}</button>}
                    {["uploading", "ready", "failed"].includes(item.status) && <button onClick={() => cancelUpload(item)} aria-label={`Hủy ${item.file.name}`}>×</button>}
                    {!queueBusy && ["completed","cancelled"].includes(item.status) && <button onClick={() => setItems((current) => current.filter((currentItem) => currentItem.id !== item.id))} aria-label={`Xóa ${item.file.name}`}>×</button>}
                  </div>
                </article>
              ))}
            </div>
          )}
        </section></>}
      </section>
    </main>
  );
}
