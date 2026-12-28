"use client";
import { useEffect, useRef, useState } from "react";

export type OpenBrowser = (url:string)=>void;
export function GoogleAuthButton({base,disabled,mode,onAuthorize,onError}:{base:string;disabled:boolean;mode:"login"|"link";onAuthorize:(base:string,open:OpenBrowser,signal:AbortSignal)=>Promise<void>;onError:(message:string)=>void}) {
 const [enabled,setEnabled]=useState(false);
 const [busy,setBusy]=useState(false);
 const active=useRef<AbortController|null>(null);
 const popup=useRef<Window|null>(null);
 const handlers=useRef({onAuthorize,onError});handlers.current={onAuthorize,onError};
 useEffect(()=>{
  setEnabled(false);setBusy(false);
  const abort=new AbortController();
  const timer=setTimeout(async()=>{
   try{
    const url=new URL(base);if(url.protocol!=="https:"&&!(url.protocol==="http:"&&["localhost","127.0.0.1","[::1]"].includes(url.hostname)))return;
    const r=await fetch(base+"/auth/google/config",{signal:abort.signal,cache:"no-store",redirect:"error"});
    if(r.ok&&!abort.signal.aborted&&(await r.json()).enabled===true&&!abort.signal.aborted)setEnabled(true);
   }catch{/* optional provider */}
  },300);
  return()=>{clearTimeout(timer);abort.abort();active.current?.abort();popup.current?.close();};
 },[base,mode]);
 async function authorize(){
  // Open synchronously during the click; detach opener before visiting Google.
  const win=window.open("about:blank","_blank");
  if(!win){handlers.current.onError("Hãy cho phép cửa sổ đăng nhập Google.");return;}
  win.opener=null;popup.current=win;
  const controller=new AbortController();active.current=controller;setBusy(true);
  try{await handlers.current.onAuthorize(base,url=>{if(controller.signal.aborted)throw new Error("Phiên đã hủy.");win.location.replace(url)},controller.signal);}
  catch(e){if(!controller.signal.aborted)handlers.current.onError(e instanceof Error?e.message:"Đăng nhập Google thất bại.");}
  finally{try{win.close()}catch{}if(active.current===controller){active.current=null;popup.current=null;setBusy(false);}}
 }
 if(!enabled)return null;
 return <div className="google-auth"><button type="button" className="text-button" disabled={disabled||busy} onClick={authorize}>{busy?"Đang kết nối Google…":mode==="login"?"Đăng nhập bằng Google":"Liên kết tài khoản Google"}</button>{busy&&<button type="button" className="text-button" onClick={()=>{active.current?.abort();popup.current?.close();}}>Hủy</button>}</div>;
}
