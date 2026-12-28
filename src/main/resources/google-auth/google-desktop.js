"use strict";
const status=document.getElementById("status"),button=document.getElementById("button");
const id=new URLSearchParams(location.search).get("flow");
history.replaceState(null,"",location.pathname);
async function post(method,data){
 const r=await fetch("./"+method,{method:"POST",headers:{"Content-Type":"application/json"},body:JSON.stringify(data),cache:"no-store"});
 if(!r.ok)throw new Error("Phiên không hợp lệ hoặc đã hết hạn. Hãy mở lại Relay.");
 return r.status===204?null:r.json();
}
(async()=>{
 try {
  if(!id||!(/^[A-Za-z0-9_-]{43}$/).test(id))throw new Error("Phiên không hợp lệ.");
  const {nonce,clientId}=await post("info",{id});
  await new Promise((resolve,reject)=>{const s=document.createElement("script");s.src="https://accounts.google.com/gsi/client";s.onload=resolve;s.onerror=reject;document.head.appendChild(s);});
  google.accounts.id.initialize({client_id:clientId,nonce,callback:async({credential})=>{
    button.replaceChildren();status.textContent="Đang xác minh...";
    try{await post("complete",{id,credential});status.textContent="Đã xác minh Google. Quay lại ứng dụng Relay; bạn có thể đóng trang này.";}
    catch(e){status.textContent=e.message;}
  }});
  google.accounts.id.renderButton(button,{theme:"outline",size:"large",text:"signin_with"});status.textContent="Chọn tài khoản Google để đăng nhập.";
 }catch(e){status.textContent=e.message||"Không tải được Google.";}
})();