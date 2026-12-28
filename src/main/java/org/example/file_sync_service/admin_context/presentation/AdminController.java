package org.example.file_sync_service.admin_context.presentation;
import java.util.*;
import org.example.file_sync_service.admin_context.application.AdminService;
import org.example.file_sync_service.admin_context.application.AdminReadModel;
import org.example.file_sync_service.admin_context.application.AdminHealthPort;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.HtmlUtils;
import lombok.RequiredArgsConstructor;
@RestController @RequiredArgsConstructor
public class AdminController{
 private final AdminService service;private final AdminHealthPort health;
 public record PolicyRequest(Boolean locked,Long quotaBytes){}
 @GetMapping(value="/admin/login",produces="text/html;charset=UTF-8")
 public ResponseEntity<String> login(CsrfToken csrf,@RequestParam(required=false) String error,@RequestParam(required=false) String logout){
  String alert=error!=null?"<p class='alert'>Sai thông tin đăng nhập hoặc bị giới hạn tạm thời.</p>":logout!=null?"<p>Đã đăng xuất.</p>":"";
  String body="<main class='card'><div class='brand'>RELAY <span>OPS</span></div><h1>Quản trị hệ thống</h1><p>Đăng nhập bằng tài khoản quản trị cấu hình trên server.</p>"+alert+"<form method='post' action='/admin/login'>"+hidden(csrf)+"<label>Tên đăng nhập<input required name='username' autocomplete='username'></label><label>Mật khẩu<input required type='password' name='password' autocomplete='current-password'></label><button>Đăng nhập</button></form></main>";
  return html("<style>body{background:#101820;color:#edf4f0;font:16px system-ui;display:grid;place-items:center;min-height:100vh;margin:0}.card{width:min(340px,85vw);background:#1b2931;border:1px solid #345047;border-radius:14px;padding:30px}.brand{color:#7de6b5;font-weight:800;letter-spacing:4px}.brand span{font-size:11px}.card p{color:#a8bcb5;font-size:14px;line-height:1.5}label{display:block;margin:16px 0}input{display:block;width:100%;box-sizing:border-box;padding:12px;border:1px solid #345047;border-radius:8px;background:#14212a;color:white;margin-top:7px}button{width:100%;border:0;background:#7de6b5;padding:13px;border-radius:8px;font-weight:700;color:#102219;cursor:pointer}.alert{color:#ffb9ae!important}</style>",body);
 }
 @GetMapping(value="/admin",produces="text/html;charset=UTF-8")
 public ResponseEntity<String> app(CsrfToken csrf,Authentication a){
  String meta="<meta name='csrf-token' content='"+esc(csrf.getToken())+"'><meta name='csrf-header' content='"+esc(csrf.getHeaderName())+"'><meta name='csrf-param' content='"+esc(csrf.getParameterName())+"'><meta name='admin-user' content='"+esc(a.getName())+"'><link rel='stylesheet' href='/admin/assets/admin.css'>";
  return html(meta,"<div id='root'></div><script type='module' src='/admin/assets/admin.js'></script>");
 }
 @GetMapping("/admin/api/summary") public AdminReadModel.Summary summary(){return service.summary();}
 @GetMapping("/admin/api/users") public AdminReadModel.UserPage users(@RequestParam(defaultValue="") String q,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return service.users(q,page,size);}
 @GetMapping("/admin/api/uploads") public List<AdminReadModel.Upload> uploads(){return service.uploads();}
 @GetMapping("/admin/api/audit") public List<AdminReadModel.Audit> audit(){return service.audit();}
 @GetMapping("/admin/api/health") public List<AdminHealthPort.Status> health(){return health.check();}
 @PutMapping("/admin/api/users/{id}/policy") public ResponseEntity<?> policy(@PathVariable UUID id,@RequestBody PolicyRequest r,Authentication admin){
  if(r.locked()==null)throw new io.github.anhvohoanghuy.identityauth.common.exception.AppException("INVALID_POLICY","locked required",io.github.anhvohoanghuy.identityauth.common.exception.ErrorType.BAD_REQUEST);
  var state=service.update(id,r.locked(),r.quotaBytes(),admin.getName());return state.drainPending()?ResponseEntity.accepted().body(state):ResponseEntity.noContent().build();
 }
 @DeleteMapping("/admin/api/users/{id}") public ResponseEntity<org.example.file_sync_service.identity_context.domain.AccountLifecycle> deleteAccount(@PathVariable UUID id,@RequestParam String confirm,Authentication admin){
  if(!id.toString().equals(confirm))throw new io.github.anhvohoanghuy.identityauth.common.exception.AppException("CONFIRM_REQUIRED","Confirm the exact account UUID",io.github.anhvohoanghuy.identityauth.common.exception.ErrorType.BAD_REQUEST);
  return ResponseEntity.accepted().body(service.requestDeletion(id,admin.getName()));
 }
 @PostMapping("/admin/api/users/{id}/cancel-delete") public ResponseEntity<org.example.file_sync_service.identity_context.domain.AccountLifecycle> cancelDeletion(@PathVariable UUID id,Authentication admin){return ResponseEntity.ok(service.cancelDeletion(id,admin.getName()));}
 @PostMapping("/admin/api/users/{id}/revoke") public ResponseEntity<Void> revoke(@PathVariable UUID id,Authentication admin){service.revoke(id,admin.getName());return ResponseEntity.noContent().build();}
 private String hidden(CsrfToken t){return "<input type='hidden' name='"+esc(t.getParameterName())+"' value='"+esc(t.getToken())+"'>";}
 private String esc(String s){return HtmlUtils.htmlEscape(s);}
 private ResponseEntity<String> html(String head,String body){return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body("<!doctype html><html lang='vi'><head><meta charset='utf-8'><meta name='viewport' content='width=device-width,initial-scale=1'><title>Relay Admin</title>"+head+"</head><body>"+body+"</body></html>");}
}
