/** Provider authorization code stays on BE; the app proves possession of a distinct verifier. */
export type Request = (path:string,body:Record<string,string>,signal:AbortSignal)=>Promise<Response>;
function b64url(bytes:Uint8Array){return btoa(String.fromCharCode(...bytes)).replace(/\+/g,"-").replace(/\//g,"_").replace(/=+$/,"");}
export async function googleOAuth(base:string, mode:"login"|"link", request:Request, open:(url:string)=>void, signal:AbortSignal, password?:string, delay=3000):Promise<Response>{
 const verifier=b64url(crypto.getRandomValues(new Uint8Array(32)));
 const challenge=b64url(new Uint8Array(await crypto.subtle.digest("SHA-256",new TextEncoder().encode(verifier))));
 const prefix=mode==="link"?"/auth/google/link":"/auth/google";
 const r=await request(prefix+"/start",{challenge},signal);
 if(!r.ok)return r;
 const data=await r.json();if(typeof data.id!=="string"||! /^[A-Za-z0-9_-]{43}$/.test(data.id))throw new Error("Mã phiên Google không hợp lệ.");
 const url=new URL("/auth/google/browser",base);url.searchParams.set("flow",data.id);
 if(signal.aborted)throw new DOMException("Aborted","AbortError");
 open(url.href);
 const deadline=Date.now()+300000;
 while(Date.now()<deadline&&!signal.aborted){
  const body:Record<string,string>={id:data.id,verifier};
  if(mode==="link")body.password=password??"";
  const response=await request(prefix+"/exchange",body,signal);if(response.status!==202)return response;
  await new Promise<void>(resolve=>setTimeout(resolve,delay));
 }
 throw new Error("Phiên Google đã hết hạn hoặc bị hủy.");
}
