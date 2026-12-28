export type CloudFile = {
  id: string;
  deviceId: string | null;
  relativePath: string;
  size: number;
  checksum: string | null;
  version: number | null;
  status: string;
  createdAt: string | null;
  updatedAt: string | null;
};

export const statusNames: Record<string, string> = {
  PENDING: "Chờ tải lên", INITIATED: "Đã khởi tạo", UPLOADING: "Đang tải lên",
  VERIFYING: "Đang xác minh", COMPLETED: "Hoàn tất", AVAILABLE: "Sẵn sàng",
  CONFLICTED: "Xung đột", FAILED: "Thất bại", ABORTED: "Đã hủy",
  CHECKSUM_MISMATCH: "Sai checksum", DELETED: "Đã xóa",
};

export function isAvailable(file: CloudFile) {
  return file.status === "COMPLETED" || file.status === "AVAILABLE";
}

export function hasError(file: CloudFile) {
  return ["CONFLICTED", "FAILED", "ABORTED", "CHECKSUM_MISMATCH"].includes(file.status);
}

export function pathSegments(path: string) {
  return path.split(/[\\/]+/).filter(Boolean);
}

export function fileName(file: CloudFile) {
  return pathSegments(file.relativePath).at(-1) || file.relativePath || file.id;
}

export function parentPath(file: CloudFile) {
  return pathSegments(file.relativePath).slice(0, -1).join("/");
}

export function formatDate(value: string | null) {
  if (!value) return "—";
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString("vi-VN");
}

export function formatBytes(bytes: number) {
  if (!Number.isFinite(bytes) || bytes < 0) return "—";
  if (!bytes) return "0 B";
  const units = ["B", "KB", "MB", "GB", "TB"];
  const index = Math.min(Math.max(0, Math.floor(Math.log(bytes) / Math.log(1024))), units.length - 1);
  return `${(bytes / 1024 ** index).toFixed(index === 0 ? 0 : 1)} ${units[index]}`;
}

export function filterFiles(files: CloudFile[], device: string, status: string, query: string) {
  const search = query.trim().toLocaleLowerCase();
  return files.filter((file) =>
    (device === "*" || (file.deviceId || "") === device) &&
    (status === "*" || status === "active" && file.status !== "DELETED" ||
      status === "errors" && hasError(file) || file.status === status) &&
    (!search || [file.relativePath, file.deviceId || "", file.checksum || ""].some((field) =>
      field.toLocaleLowerCase().includes(search))),
  );
}

export function listFolder(files: CloudFile[], folder: string) {
  const prefix = pathSegments(folder);
  const directories = new Map<string, number>();
  const directFiles: CloudFile[] = [];
  for (const file of files) {
    const parts = pathSegments(file.relativePath);
    if (!prefix.every((part, index) => part === parts[index]) || parts.length <= prefix.length) continue;
    if (parts.length === prefix.length + 1) directFiles.push(file);
    else {
      const child = parts[prefix.length];
      directories.set(child, (directories.get(child) || 0) + 1);
    }
  }
  return { folders: [...directories.entries()].sort(([a], [b]) => a.localeCompare(b, "vi")), files: directFiles };
}

export async function responseError(response: Response) {
  try {
    const body = await response.json() as { message?: string; detail?: string };
    if (body.message || body.detail) return body.message || body.detail || "";
  } catch { /* proxy or unavailable endpoint */ }
  if (response.status === 401 || response.status === 403) return "Phiên đăng nhập không có quyền truy cập. Vui lòng đăng nhập lại.";
  if (response.status === 404) return "Không tìm thấy dữ liệu hoặc API này chưa được triển khai.";
  return `Yêu cầu thất bại (HTTP ${response.status}).`;
}