"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import { CloudFile, fileName, filterFiles, formatBytes, formatDate, hasError, isAvailable, listFolder, parentPath, pathSegments, responseError, statusNames } from "./cloudFiles";

export type ApiFetch = (path: string, init?: RequestInit) => Promise<Response>;
export type LoadStatus = "idle" | "loading" | "connected" | "error";
export type CloudView = "files" | "activity" | "devices";

export function useCloudCatalog(apiFetch: ApiFetch, enabled: boolean, revision: number) {
  const [files, setFiles] = useState<CloudFile[]>([]);
  const [status, setStatus] = useState<LoadStatus>("idle");
  const [error, setError] = useState("");
  const apiRef = useRef(apiFetch);
  useEffect(() => { apiRef.current = apiFetch; }, [apiFetch]);
  useEffect(() => {
    if (!enabled) {
      setFiles([]); setStatus("idle"); setError("");
      return;
    }
    const controller = new AbortController();
    setStatus("loading");
    setError("");
    void (async () => {
      try {
        const response = await apiRef.current("/files", { signal: controller.signal });
        if (!response.ok) throw new Error(await responseError(response));
        const data: unknown = await response.json();
        if (!Array.isArray(data)) throw new Error("Máy chủ trả về danh sách file không hợp lệ.");
        if (!controller.signal.aborted) {
          setFiles(data as CloudFile[]); setStatus("connected");
        }
      } catch (failure) {
        if (!controller.signal.aborted) {
          setError(failure instanceof Error ? failure.message : "Không thể kết nối máy chủ.");
          setStatus("error");
        }
      }
    })();
    return () => controller.abort();
  }, [enabled, revision]);
  return { files, status, error };
}

type Props = {
  view: CloudView;
  files: CloudFile[];
  status: LoadStatus;
  error: string;
  apiFetch: ApiFetch;
  refresh: () => void;
  openUploads: (folder?: string) => void;
  pendingUploads: number;
  uploadErrors: number;
};

function Badge({ file }: { file: CloudFile }) {
  return <span className={`cloud-badge ${isAvailable(file) ? "good" : hasError(file) ? "bad" : "neutral"}`}>{statusNames[file.status] || file.status}</span>;
}

export function CloudFilesPanel({ view, files, status, error, apiFetch, refresh, openUploads, pendingUploads, uploadErrors }: Props) {
  const [device, setDevice] = useState("*");
  const [filter, setFilter] = useState(view === "files" ? "active" : "*");
  const [query, setQuery] = useState("");
  const [folder, setFolder] = useState("");
  const [selection, setSelection] = useState<CloudFile | null>(null);
  const [deletion, setDeletion] = useState<CloudFile | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  const [message, setMessage] = useState("");
  const [actionError, setActionError] = useState("");
  const cancelDeleteRef = useRef<HTMLButtonElement>(null);
  const devices = useMemo(() => [...new Set(files.map((file) => file.deviceId || ""))].sort(), [files]);
  const filtered = useMemo(() => filterFiles(files, device, filter, query), [files, device, filter, query]);
  const current = useMemo(() => listFolder(filtered, folder), [filtered, folder]);
  const sorted = (query.trim() || view === "activity" ? filtered : current.files).slice().sort((a, b) => {
    if (view === "activity") return (b.updatedAt || b.createdAt || "").localeCompare(a.updatedAt || a.createdAt || "");
    return fileName(a).localeCompare(fileName(b), "vi");
  });
  const paths = pathSegments(folder);
  const online = status === "connected";

  useEffect(() => { if (deletion) cancelDeleteRef.current?.focus(); }, [deletion]);

  async function download(file: CloudFile) {
    setBusy(file.id); setActionError(""); setMessage("");
    try {
      const response = await apiFetch(`/files/${encodeURIComponent(file.id)}/download`);
      if (!response.ok) throw new Error(await responseError(response));
      const blob = await response.blob();
      const url = URL.createObjectURL(blob);
      const link = document.createElement("a");
      link.href = url; link.download = fileName(file);
      document.body.appendChild(link); link.click(); link.remove();
      setTimeout(() => URL.revokeObjectURL(url), 60_000);
      setMessage(`Đã gửi “${fileName(file)}” đến trình quản lý tải xuống của trình duyệt.`);
    } catch (failure) {
      setActionError(failure instanceof Error ? failure.message : "Không thể tải file xuống.");
    } finally { setBusy(null); }
  }

  async function deleteFile() {
    if (!deletion) return;
    setBusy(deletion.id); setActionError(""); setMessage("");
    try {
      const response = await apiFetch(`/files/${encodeURIComponent(deletion.id)}`, { method: "DELETE" });
      if (!response.ok) throw new Error(await responseError(response));
      setMessage(`Đã xóa “${fileName(deletion)}” khỏi danh sách file đang hoạt động.`);
      setSelection(null); setDeletion(null); refresh();
    } catch (failure) {
      setActionError(failure instanceof Error ? failure.message : "Không thể xóa file.");
      setDeletion(null);
    } finally { setBusy(null); }
  }

  return <>
    <section className="stats-row cloud-stats" aria-label="Tổng quan dữ liệu cloud">
      <div className="stat"><span>File sẵn sàng</span><strong>{online ? files.filter(isAvailable).length : "—"}</strong></div>
      <div className="stat"><span>Cần chú ý</span><strong>{online ? files.filter(hasError).length : "—"}</strong></div>
      <div className="stat wide"><span>Dữ liệu sẵn sàng trên cloud</span><strong>{online ? formatBytes(files.filter(isAvailable).reduce((sum, file) => sum + file.size, 0)) : "—"}</strong></div>
    </section>
    <section className="queue-card cloud-card" aria-label={view === "activity" ? "Lịch sử và lỗi" : view === "devices" ? "Thiết bị" : "Duyệt file"}>
      <div className="section-heading">
        <div><p className="eyebrow">{view === "activity" ? "NHẬT KÝ ĐỒNG BỘ" : view === "devices" ? "NGUỒN DỮ LIỆU" : "FILE CỦA TÔI"}</p><h2>{view === "activity" ? "Lịch sử và lỗi" : view === "devices" ? "Thiết bị và thư mục" : "Duyệt file cloud"}</h2></div>
        <button className="secondary-button" onClick={refresh} disabled={status === "loading"}>{status === "loading" ? "Đang tải…" : "↻ Làm mới"}</button>
      </div>
      {status === "loading" && <div className="notice" role="status">Đang lấy danh sách file từ máy chủ…</div>}
      {status === "error" && <div className="error-message" role="alert"><strong>Không thể đọc dữ liệu cloud.</strong> {error}{files.length > 0 && " Dữ liệu dưới đây là danh sách đã tải trước đó; thao tác bị khóa đến khi kết nối trở lại."}</div>}
      {actionError && <div className="error-message" role="alert">{actionError}</div>}
      {message && <div className="notice success" role="status">{message}</div>}
      {view === "devices" ? <>
        <div className="notice"><strong>Trình duyệt không tự theo dõi thư mục trên máy.</strong> Web Relay chỉ tải lên thủ công, duyệt và tải xuống file cloud. Muốn tự đồng bộ khi file thay đổi, hãy chạy Java client nền và cấu hình thư mục gốc trên thiết bị đó.</div>
        <p className="muted">Thiết bị dưới đây được suy ra từ metadata file, không phải danh sách thiết bị đang trực tuyến.</p>
        {online && devices.length === 0 && <div className="empty-state"><span>00</span><p>Chưa có thiết bị nào có file trên cloud.</p></div>}
        {devices.map((id) => {
          const own = files.filter((file) => (file.deviceId || "") === id && file.status !== "DELETED");
          const roots = [...new Set(own.map((file) => pathSegments(parentPath(file))[0] || "Thư mục gốc"))].sort();
          return <article className="device-row" key={id}><div className="device-icon">▣</div><div><strong>{id || "Thiết bị không xác định"}</strong><p>{own.length} file · {formatBytes(own.filter(isAvailable).reduce((sum, file) => sum + file.size, 0))} sẵn sàng</p><p className="muted">Thư mục cloud: {roots.join(", ") || "—"}</p></div></article>;
        })}
      </> : <>
        {view === "activity" && <div className="notice"><b>{pendingUploads}</b> file chờ hoặc đang tải · <b>{uploadErrors}</b> lỗi trong phiên web này. <button className="text-button" onClick={() => openUploads()}>Mở hàng đợi để thử lại / hủy</button><p>Lịch sử dưới đây là trạng thái mới nhất của file trên máy chủ, không phải từng sự kiện chi tiết. File lỗi từ thiết bị khác cần thử lại trên thiết bị gốc hoặc chọn lại file để tải lên.</p></div>}
        <div className="catalog-filters">
          <label>Tìm file<input value={query} onChange={(event) => setQuery(event.target.value)} placeholder="Tên, đường dẫn, checksum…" /></label>
          <label>Thiết bị<select value={device} onChange={(event) => {setDevice(event.target.value); setFolder("");}}><option value="*">Tất cả thiết bị</option>{devices.map((id) => <option key={id} value={id}>{id || "Không xác định"}</option>)}</select></label>
          <label>Trạng thái<select value={filter} onChange={(event) => {setFilter(event.target.value); setFolder("");}}><option value="active">Chưa xóa</option><option value="*">Tất cả trạng thái</option><option value="errors">Lỗi / đã hủy</option>{Object.entries(statusNames).map(([key, label]) => <option key={key} value={key}>{label}</option>)}</select></label>
        </div>
        {view === "files" && !query.trim() && <div className="breadcrumb-row"><nav aria-label="Đường dẫn cloud"><button onClick={() => setFolder("")}>Gốc</button>{paths.map((path, index) => <span key={index}> / <button onClick={() => setFolder(paths.slice(0, index + 1).join("/"))}>{path}</button></span>)}</nav><button className="text-button" onClick={() => openUploads(folder)}>+ Tải file vào đây</button></div>}
        {view === "files" && !query.trim() && current.folders.map(([name, count]) => <button className="cloud-folder" key={name} onClick={() => setFolder([...paths, name].join("/"))}><span className="folder-icon">▰</span><strong>{name}</strong><span>{count} file ›</span></button>)}
        {online && sorted.length === 0 && (view !== "files" || query.trim() || current.folders.length === 0) && <div className="empty-state"><span>00</span><p>{files.length === 0 ? "Chưa có file trên cloud. Hãy tải file đầu tiên." : "Không có file phù hợp trong mục này."}</p></div>}
        <div className="cloud-list">
          {sorted.map((file) => <article className="cloud-row" key={file.id}>
            <div className="file-type">{fileName(file).split(".").at(-1)?.slice(0, 4).toUpperCase() || "FILE"}</div>
            <div className="cloud-file-main">
              <button className="file-name-button" onClick={() => setSelection(file)} title={file.relativePath}>{fileName(file)}</button>
              <span className="path-text">{parentPath(file) || "Thư mục gốc"} · {file.deviceId || "Không rõ thiết bị"}</span>
              <div className="cloud-meta"><span>{formatBytes(file.size)}</span><Badge file={file} /><span>{formatDate(file.updatedAt || file.createdAt)}</span><span>v{file.version ?? "—"}</span></div>
            </div>
            <div className="cloud-actions">
              <button className="secondary-button" onClick={() => setSelection(file)}>Chi tiết</button>
              {isAvailable(file) && <button className="secondary-button" disabled={!online || busy !== null} onClick={() => void download(file)}>{busy === file.id ? "Đang xử lý…" : "↓ Tải xuống"}</button>}
              {file.status !== "DELETED" && <button className="secondary-button danger-button" disabled={!online || busy !== null} onClick={() => setDeletion(file)}>Xóa</button>}
            </div>
          </article>)}
        </div>
      </>}
    </section>
    {selection && <div className="modal-backdrop" onClick={() => setSelection(null)}><section className="modal-card" role="dialog" aria-modal="true" aria-label="Chi tiết file" onClick={(event) => event.stopPropagation()} onKeyDown={(event) => {if (event.key === "Escape") setSelection(null);}}>
      <div className="section-heading"><h2>Thông tin file</h2><button className="secondary-button" onClick={() => setSelection(null)} autoFocus>Đóng</button></div>
      <dl className="metadata">
        <dt>Tên file</dt><dd>{fileName(selection)}</dd><dt>Đường dẫn</dt><dd>{selection.relativePath}</dd><dt>Thiết bị</dt><dd>{selection.deviceId || "—"}</dd><dt>Trạng thái</dt><dd><Badge file={selection} /></dd><dt>Kích thước</dt><dd>{formatBytes(selection.size)} ({selection.size} B)</dd><dt>Phiên bản</dt><dd>{selection.version ?? "—"}</dd><dt>Checksum</dt><dd className="mono-break">{selection.checksum || "Chưa xác minh"}</dd><dt>Tạo lúc</dt><dd>{formatDate(selection.createdAt)}</dd><dt>Cập nhật lúc</dt><dd>{formatDate(selection.updatedAt)}</dd><dt>ID</dt><dd className="mono-break">{selection.id}</dd>
      </dl>
    </section></div>}
    {deletion && <div className="modal-backdrop"><section className="modal-card" role="alertdialog" aria-modal="true" aria-labelledby="delete-title" onKeyDown={(event) => {if (event.key === "Escape" && !busy) setDeletion(null);}}>
      <h2 id="delete-title">Xóa file cloud?</h2><p><strong>{deletion.relativePath}</strong></p><p className="muted">File sẽ được đánh dấu đã xóa trên máy chủ. Thao tác này không xóa file cục bộ trên thiết bị.</p>
      <div className="modal-actions"><button ref={cancelDeleteRef} className="secondary-button" disabled={busy !== null} onClick={() => setDeletion(null)}>Giữ lại</button><button className="primary-button remove-button" disabled={busy !== null} onClick={() => void deleteFile()}>{busy ? "Đang xóa…" : "Xác nhận xóa"}</button></div>
    </section></div>}
  </>;
}