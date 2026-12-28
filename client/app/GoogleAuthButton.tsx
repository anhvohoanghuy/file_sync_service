"use client";
import { useEffect, useRef, useState } from "react";

type GoogleApi = {
  initialize(options: {client_id:string; nonce:string; callback:(response:{credential?:string})=>void}):void;
  renderButton(target:HTMLElement, options:{theme:string;size:string;text:string}):void;
};
function googleApi(){return (window as typeof window & {google?:{accounts:{id:GoogleApi}}}).google?.accounts.id}
let scriptLoad:Promise<void>|undefined;
function loadGoogle():Promise<void>{
 if(googleApi()) return Promise.resolve();
 if(!scriptLoad) scriptLoad=new Promise<void>((resolve,reject)=>{
  const script=document.createElement("script");script.src="https://accounts.google.com/gsi/client";script.async=true;
  script.onload=()=>resolve();script.onerror=()=>{scriptLoad=undefined;script.remove();reject(new Error("Không tải được trang đăng nhập Google."));};document.head.appendChild(script);
 });
 return scriptLoad;
}
export function GoogleAuthButton({base,disabled,mode,onCredential,onError}:{base:string;disabled:boolean;mode:"login"|"link";onCredential:(credential:string,nonce:string,base:string)=>Promise<void>;onError:(message:string)=>void}){
 const [enabled,setEnabled]=useState(false);
 const [ready,setReady]=useState(false);
 const [busy,setBusy]=useState(false);
 const host=useRef<HTMLDivElement>(null);
 const generation=useRef(0);
 const handlers=useRef({onCredential,onError,disabled});handlers.current={onCredential,onError,disabled};
 const clientId=useRef("");
 useEffect(()=>{
  const mine=++generation.current;let timer:ReturnType<typeof setTimeout>|undefined;
  setEnabled(false);setReady(false);setBusy(false);if(host.current)host.current.replaceChildren();
  const abort=new AbortController();
  timer=setTimeout(async()=>{
   try{
    const origin=new URL(base);if(origin.protocol!=="https:"&&!(origin.protocol==="http:"&&["localhost","127.0.0.1","[::1]"].includes(origin.hostname)))return;
    const response=await fetch(base+"/auth/google/config",{signal:abort.signal,cache:"no-store"});
    if(!response.ok)return;
    const config=await response.json() as {enabled?:boolean;clientId?:string};
    if(generation.current===mine&&config.enabled&&typeof config.clientId==="string"&&config.clientId.endsWith(".apps.googleusercontent.com")){
     clientId.current=config.clientId;setEnabled(true);
    }
   }catch{/* Optional provider off or unavailable; local auth stays usable. */}
  },300);
  return()=>{clearTimeout(timer);abort.abort();generation.current++};
 },[base,mode]);
 async function prepare(){
  const mine=++generation.current;setBusy(true);setReady(false);
  try{
   const response=await fetch(base+"/auth/google/challenge",{method:"POST",cache:"no-store"});
   if(!response.ok)throw new Error("Không thể tạo phiên Google. Hãy thử lại.");
   const data=await response.json() as {nonce?:string};const nonce=data.nonce;
   if(!nonce)throw new Error("Không nhận được mã phiên Google.");
   await loadGoogle();
   if(generation.current!==mine||!host.current)return;
   const api=googleApi();if(!api)throw new Error("Google không sẵn sàng.");
   host.current.replaceChildren();
   api.initialize({client_id:clientId.current,nonce,callback:async(response)=>{
    if(generation.current!==mine||!response.credential||handlers.current.disabled)return;
    generation.current++;setBusy(true);setReady(false);host.current?.replaceChildren();
    try{await handlers.current.onCredential(response.credential,nonce,base);}
    catch(error){handlers.current.onError(error instanceof Error?error.message:"Không thể đăng nhập Google.");}
    finally{setBusy(false);}
   }});
   api.renderButton(host.current,{theme:"outline",size:"large",text:mode==="login"?"signin_with":"continue_with"});setReady(true);
  }catch(error){if(generation.current===mine)handlers.current.onError(error instanceof Error?error.message:"Không thể chuẩn bị Google.");}
  finally{if(generation.current===mine)setBusy(false);}
 }
 if(!enabled)return null;
 return <div className="google-auth"><button type="button" className="text-button" disabled={disabled||busy} onClick={prepare}>{ready?"Tạo lại phiên Google":busy?"Đang kết nối Google…":mode==="login"?"Đăng nhập bằng Google":"Liên kết tài khoản Google"}</button><div ref={host} aria-live="polite" style={{display:ready&&!disabled?"block":"none"}}/></div>;
}