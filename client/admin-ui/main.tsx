import React,{useEffect,useState} from "react";
import {createRoot} from "react-dom/client";
import "./style.css";
type Summary={users:number;lockedUsers:number;files:number;logicalBytes:number;pendingUploads:number;failedUploads:number;activeSessions:number};
type User={id:string;name:string;email:string;verified:boolean;roles:string[];providers:string[];files:number;bytes:number;reservedBytes:number;locked:boolean;quotaBytes:number|null;lifecycleStatus:string;purgeAfter:string|null;drainPending:boolean};
type Page={rows:User[];total:number;page:number;size:number};
type Upload={id:string;userId:string;status:string;bytes:number;updatedAt:string};
type Audit={actor:string;action:string;userId:string;detail:string;at:string};
type Health={name:string;healthy:boolean;ms:number};
const meta=(name:string)=>document.querySelector<HTMLMetaElement>('meta[name="'+name+'"]')?.content||"";
const fmt=(n:number)=>new Intl.NumberFormat("vi-VN").format(n);
const size=(n:number)=>{if(!n)return "0 B";const u=["B","KiB","MiB","GiB","TiB","PiB"];let i=Math.min(Math.floor(Math.log(n)/Math.log(1024)),u.length-1);return (n/1024**i).toLocaleString("vi-VN",{maximumFractionDigits:1})+" "+u[i]};
const date=(v:string)=>new Date(v).toLocaleString("vi-VN");
async function api<T>(path:string,method="GET",body?:unknown):Promise<T>{
 const r=await fetch("/admin/api/"+path,{method,credentials:"same-origin",cache:"no-store",headers:{"Accept":"application/json",...(method==="GET"?{}:{"Content-Type":"application/json",[meta("csrf-header")]:meta("csrf-token")})},body:body===undefined?undefined:JSON.stringify(body)});
 if(r.status===401||r.redirected&&r.url.includes("/admin/login")){window.location.assign("/admin/login");throw new Error("Phiên đã hết hạn.")}
 if(!r.ok){let message="Yêu cầu thất bại ("+r.status+")";try{message=(await r.json()).message||message}catch{}throw new Error(message)}
 return r.status===204?undefined as T:await r.json();
}
function Badge({children,tone="green"}:{children:React.ReactNode;tone?:string}){return <span className={"badge "+tone}>{children}</span>}
function Overview({summary,health,loading}:{summary?:Summary;health:Health[];loading:boolean}){
 const rows=summary?[["Tài khoản đăng ký",summary.users,"Tất cả người dùng"],["Tài khoản bị khóa",summary.lockedUsers,"Không thể truy cập API"],["Phiên refresh hoạt động",summary.activeSessions,"Chưa hết hạn và chưa thu hồi"]]:[];
 const distribution=summary?[{label:"File đã lưu",value:summary.files,tone:"ready",detail:"Sẵn sàng / hoàn tất"},{label:"Đang xử lý",value:summary.pendingUploads,tone:"pending",detail:"Chờ, upload, xác minh"},{label:"Lỗi / hủy",value:summary.failedUploads,tone:"failed",detail:"Lỗi hoặc phiên bị hủy"}]:[];
 const total=distribution.reduce((n,x)=>n+x.value,0);
 return <section className="overview">
  {summary?<div className="overview-columns">
   <section className="data-section"><div className="section-kicker">STORAGE & IDENTITY</div><h2>Dữ liệu và tài khoản</h2>
    <div className="storage-hero"><span>Tổng dung lượng logic</span><strong>{size(summary.logicalBytes)}</strong><p>Dung lượng metadata đã sẵn sàng, không tính file đã xóa mềm.</p></div>
    <dl className="metric-list">{rows.map(([label,value,detail])=><div key={String(label)}><dt><strong>{label}</strong><small>{detail}</small></dt><dd>{fmt(Number(value))}</dd></div>)}</dl>
   </section>
   <section className="data-section sync-section"><div className="section-kicker">FILE LIFECYCLE</div><h2>Tiến trình đồng bộ</h2>
    <div className="sync-total"><span>Bản ghi theo trạng thái</span><strong>{fmt(total)}</strong></div>
    <div className="distribution" aria-label={"Phân bố "+total+" bản ghi"}>{total?distribution.map(x=><span key={x.tone} className={x.tone} style={{flexBasis:(x.value/total*100)+"%"}} title={x.label+": "+fmt(x.value)}/>):<span className="no-data"/>}</div>
    <div className="distribution-note">Không tính file đã xóa mềm</div>
    <ul className="legend">{distribution.map(x=><li key={x.tone}><span className={"legend-dot "+x.tone}/><div><strong>{x.label}</strong><small>{x.detail}</small></div><b>{fmt(x.value)}</b></li>)}</ul>
   </section>
  </div>:<div className="empty-overview">{loading?"Đang tải số liệu…":"Chưa có dữ liệu."}</div>}
  <section className="service-section"><div className="section-head"><div><div className="section-kicker">INFRASTRUCTURE</div><h2>Trạng thái dịch vụ</h2><p>Kiểm tra trực tiếp mỗi lần làm mới, không phải giám sát liên tục.</p></div><span className="health-summary">{health.length?health.filter(x=>x.healthy).length+" / "+health.length+" dịch vụ hoạt động":"Chưa kiểm tra"}</span></div>
   <div className="health">{health.length?health.map(h=><div className="healthRow" key={h.name}><span className={"dot "+(h.healthy?"":"bad")}/><strong>{h.name}</strong><span className={"status-label "+(h.healthy?"ok":"down")}>{h.healthy?"Hoạt động":"Không kết nối"}</span><small>{h.ms} ms</small></div>):<p className="empty">Chưa có kết quả kiểm tra.</p>}</div>
  </section>
 </section>
}
function App(){
 const [view,setView]=useState("overview"),[summary,setSummary]=useState<Summary>(),[health,setHealth]=useState<Health[]>([]),[page,setPage]=useState<Page>(),[uploads,setUploads]=useState<Upload[]>([]),[audit,setAudit]=useState<Audit[]>([]),[search,setSearch]=useState(""),[query,setQuery]=useState(""),[number,setNumber]=useState(0),[loading,setLoading]=useState(false),[error,setError]=useState(""),[edit,setEdit]=useState<User|null>(null),[locked,setLocked]=useState(false),[quota,setQuota]=useState(""),[mutating,setMutating]=useState(false);
 async function refresh(){setLoading(true);setError("");try{
   if(view==="overview"){setSummary(await api<Summary>("summary"));try{setHealth(await api<Health[]>("health"))}catch{setHealth([])}}
   if(view==="users")setPage(await api<Page>("users?q="+encodeURIComponent(query)+"&page="+number+"&size=20"));
   if(view==="uploads")setUploads(await api<Upload[]>("uploads"));
   if(view==="audit")setAudit(await api<Audit[]>("audit"));
 }catch(e){setError(e instanceof Error?e.message:"Không tải được dữ liệu.")}finally{setLoading(false)}}
 useEffect(()=>{void refresh()},[view,query,number]);
 const tabs=[["overview","▦","Tổng quan"],["users","♙","Người dùng"],["uploads","⇅","Đồng bộ"],["audit","☷","Nhật ký quản trị"]];
 const titles:Record<string,string>={overview:"Tổng quan hệ thống",users:"Quản lý người dùng",uploads:"Tiến trình đồng bộ",audit:"Nhật ký thao tác"};
 function open(u:User){setEdit(u);setLocked(u.locked);setQuota(u.quotaBytes===null?"":String(u.quotaBytes/1073741824));setError("")}
 async function save(){if(!edit)return;let bytes=quota.trim()===""?null:Math.round(Number(quota)*1073741824);if(bytes!==null&&(!Number.isSafeInteger(bytes)||bytes<0)){setError("Quota không hợp lệ.");return}if(!confirm("Lưu thay đổi chính sách cho "+edit.email+"?"))return;setMutating(true);try{await api("users/"+edit.id+"/policy","PUT",{locked,quotaBytes:bytes});setEdit(null);await refresh()}catch(e){setError((e as Error).message)}finally{setMutating(false)}}
 async function revoke(u:User){if(!confirm("Thu hồi toàn bộ refresh session của "+u.email+"? Access token hiện tại hết hiệu lực khi hết hạn."))return;setMutating(true);try{await api("users/"+u.id+"/revoke","POST");await refresh()}catch(e){setError((e as Error).message)}finally{setMutating(false)}}
 async function requestDelete(u:User){
  const answer=prompt("Yêu cầu xóa tài khoản "+u.email+". Tài khoản bị khóa ngay; dữ liệu được giữ 30 ngày trước khi xóa vĩnh viễn. Nhập chính xác UUID để xác nhận:\n"+u.id);
  if(answer!==u.id)return;
  setMutating(true);try{await api("users/"+u.id+"?confirm="+encodeURIComponent(answer),"DELETE");await refresh()}catch(e){setError((e as Error).message)}finally{setMutating(false)}
 }
 async function cancelDelete(u:User){
  if(!confirm("Hủy yêu cầu xóa "+u.email+"? Tài khoản vẫn bị khóa đến khi mở khóa riêng."))return;
  setMutating(true);try{await api("users/"+u.id+"/cancel-delete","POST");await refresh()}catch(e){setError((e as Error).message)}finally{setMutating(false)}
 }
 return <div className="shell"><aside><div className="logo"><span className="mark">R</span><div><b>RELAY</b><small>OPERATIONS</small></div></div><div className="navlabel">WORKSPACE</div><nav>{tabs.map(([id,icon,label])=><button key={id} className={view===id?"active":""} onClick={()=>setView(id)}><span>{icon}</span>{label}</button>)}</nav><div className="sidefoot"><div className="avatar">{meta("admin-user").slice(0,1).toUpperCase()}</div><div><b>{meta("admin-user")}</b><small>Quản trị hệ thống</small></div></div><form method="post" action="/admin/logout"><input type="hidden" name={meta("csrf-param")} value={meta("csrf-token")}/><button className="logout">Đăng xuất ↗</button></form></aside>
 <main><header><div><div className="eyebrow">FILE SYNC / ADMIN</div><h1>{titles[view]}</h1><p>Dữ liệu trực tiếp từ backend · Không truy cập nội dung file</p></div><button className="secondary" onClick={()=>void refresh()} disabled={loading}>{loading?"Đang tải…":"↻ Làm mới"}</button></header>
 {error&&<div className="error" role="alert">{error}</div>}
 {view==="overview"&&<Overview summary={summary} health={health} loading={loading}/>}
 {view==="users"&&<section className="panel"><div className="panelTitle"><div><h2>Tài khoản</h2><p>Quota áp dụng cho dung lượng logic và file đang upload; trống = không giới hạn.</p></div><form className="search" onSubmit={e=>{e.preventDefault();setNumber(0);setQuery(search)}}><input aria-label="Tìm người dùng" placeholder="Tìm tên hoặc email" value={search} onChange={e=>setSearch(e.target.value)}/><button className="secondary">Tìm</button></form></div><div className="tablewrap"><table><thead><tr><th>Người dùng</th><th>Vai trò / đăng nhập</th><th>File</th><th>Dung lượng / quota</th><th>Trạng thái</th><th>Thao tác</th></tr></thead><tbody>{page?.rows.map(u=><tr key={u.id}><td><strong>{u.name}</strong><small>{u.email}</small><small className="mono">{u.id}</small></td><td>{u.roles.join(", ")||"—"}<small>{u.providers.join(", ")||"—"} · {u.verified?"Email xác minh":"Chưa xác minh"}</small></td><td>{fmt(u.files)}</td><td><b>{size(u.bytes)}</b> / {u.quotaBytes===null?"∞":size(u.quotaBytes)}<small>Đã giữ chỗ: {size(u.reservedBytes)}</small></td><td><Badge tone={u.locked?"red":"green"}>{u.lifecycleStatus==="DELETE_PENDING"?"Chờ xóa":u.lifecycleStatus==="PURGING"?"Đang xóa":u.locked?"Bị khóa":"Đang hoạt động"}</Badge>{u.drainPending&&<small>Đang dừng luồng</small>}{u.purgeAfter&&<small>Đến hạn: {date(u.purgeAfter)}</small>}</td><td><button className="secondary small" disabled={u.lifecycleStatus==="DELETE_PENDING"||u.lifecycleStatus==="PURGING"} onClick={()=>open(u)}>Chính sách</button> <button className="secondary small" disabled={mutating} onClick={()=>void revoke(u)}>Thu hồi phiên</button> {u.lifecycleStatus==="DELETE_PENDING"?<button className="secondary small" disabled={mutating||u.drainPending||!u.purgeAfter||new Date(u.purgeAfter).getTime()<=Date.now()} onClick={()=>void cancelDelete(u)}>Hủy xóa</button>:u.lifecycleStatus!=="PURGING"&&<button className="secondary small danger" disabled={mutating} onClick={()=>void requestDelete(u)}>Yêu cầu xóa</button>}</td></tr>)}</tbody></table>{!page?.rows.length&&<div className="empty">{loading?"Đang tải…":"Không có người dùng."}</div>}</div><footer><span>{fmt(page?.total||0)} tài khoản</span><button className="secondary" disabled={!number||loading} onClick={()=>setNumber(number-1)}>← Trước</button><span>Trang {number+1}</span><button className="secondary" disabled={!page||(number+1)*page.size>=page.total||loading} onClick={()=>setNumber(number+1)}>Sau →</button></footer></section>}
 {view==="uploads"&&<section className="panel"><div className="panelTitle"><div><h2>100 bản ghi gần nhất</h2><p>Trạng thái metadata đồng bộ, không hiển thị tên hoặc nội dung file.</p></div></div><div className="tablewrap"><table><thead><tr><th>Upload ID</th><th>Chủ sở hữu</th><th>Trạng thái</th><th>Kích thước</th><th>Cập nhật</th></tr></thead><tbody>{uploads.map(u=><tr key={u.id}><td className="mono">{u.id}</td><td className="mono">{u.userId}</td><td><Badge tone={["FAILED","ABORTED","CHECKSUM_MISMATCH"].includes(u.status)?"red":"green"}>{u.status}</Badge></td><td>{size(u.bytes)}</td><td>{date(u.updatedAt)}</td></tr>)}</tbody></table>{!uploads.length&&<p className="empty">Chưa có bản ghi.</p>}</div></section>}
 {view==="audit"&&<section className="panel"><div className="panelTitle"><div><h2>100 thao tác quản trị gần nhất</h2><p>Chỉ lưu hành động admin, không chứa mật khẩu hoặc token.</p></div></div><div className="tablewrap"><table><thead><tr><th>Thời gian</th><th>Quản trị</th><th>Hành động</th><th>User ID</th><th>Chi tiết</th></tr></thead><tbody>{audit.map((a,i)=><tr key={i}><td>{date(a.at)}</td><td>{a.actor}</td><td>{a.action}</td><td className="mono">{a.userId}</td><td>{a.detail}</td></tr>)}</tbody></table>{!audit.length&&<p className="empty">Chưa có thao tác.</p>}</div></section>}
 </main>{edit&&<div className="overlay" role="dialog" aria-modal="true"><section className="modal"><h2>Chính sách người dùng</h2><p>{edit.email}</p><label className="check"><input type="checkbox" checked={locked} onChange={e=>setLocked(e.target.checked)}/> Khóa tài khoản (chặn API và thu hồi phiên refresh)</label><label>Giới hạn lưu trữ (GiB)<input type="number" min="0" step="0.1" value={quota} placeholder="Không giới hạn" onChange={e=>setQuota(e.target.value)}/></label><p className="hint">Đặt quota thấp hơn dung lượng hiện có không xóa file. Chỉ chặn upload mới vượt giới hạn.</p>{error&&<p className="error">{error}</p>}<div className="modalbuttons"><button className="secondary" onClick={()=>setEdit(null)} disabled={mutating}>Hủy</button><button className="primary" onClick={()=>void save()} disabled={mutating}>Lưu</button></div></section></div>}</div>
}
createRoot(document.getElementById("root")!).render(<App/>);
