export const DEFAULT_CHUNK_SIZE=8*1024*1024;
export const MAX_LANES=4;
export type PartState="queued"|"active"|"done"|"failed";
export type PartProgress={states:PartState[];completed:number;confirmedBytes:number;active:number;percent:number};
export function chunkSize(size:number){return Math.min(64*1024*1024,Math.max(DEFAULT_CHUNK_SIZE,Math.ceil(size/(10000*1024*1024))*1024*1024))}
export function plan(size:number){const chunk=chunkSize(size);return {chunk,count:Math.ceil(size/chunk),lanes:Math.min(MAX_LANES,Math.ceil(size/chunk))}}
export function snapshot(states:PartState[],bytes:number,chunk:number):PartProgress{
 let completed=0,confirmedBytes=0,active=0;
 states.forEach((s,i)=>{if(s==="done"){completed++;confirmedBytes+=Math.min(chunk,Math.max(0,bytes-i*chunk))}else if(s==="active")active++});
 return {states:[...states],completed,confirmedBytes,active,percent:bytes?Math.floor(confirmedBytes/bytes*94):0};
}
/** Stop scheduling on first failure/cancellation, but wait for all started requests to settle before abort/complete. */
export async function uploadMultipart(size:number,chunk:number,count:number,send:(index:number)=>Promise<void>,onProgress:(p:PartProgress)=>void,cancelled:()=>boolean):Promise<number[]>{
 if(count>10000)throw new Error("File vượt quá số part tối đa.");
 const states:PartState[]=Array.from({length:count},()=>"queued");
 let cursor=0;let failed=false;let failure:unknown;
 const progress=()=>onProgress(snapshot(states,size,chunk));
 progress();
 async function worker(){
  while(!failed&&!cancelled()&&cursor<count){
   const i=cursor++;states[i]="active";progress();
   try{await send(i);states[i]="done"}
   catch(e){states[i]="failed";if(!failed){failed=true;failure=e}}
   finally{progress()}
  }
 }
 await Promise.allSettled(Array.from({length:Math.min(MAX_LANES,count)},()=>worker()));
 if(cancelled())throw new Error("UPLOAD_CANCELLED");
 if(failed)throw failure;
 return Array.from({length:count},(_,i)=>i+1);
}
export function segments(states:PartState[],count:number,max=40){
 if(!count)return [];
 const buckets=Math.min(count,max);
 return Array.from({length:buckets},(_,i)=>{
  const from=Math.floor(i*count/buckets),to=Math.floor((i+1)*count/buckets);
  const group=states.slice(from,to);
  const done=group.filter(s=>s==="done").length;
  const active=group.filter(s=>s==="active").length;
  const failed=group.some(s=>s==="failed");
  return {from:from+1,to,done,active,failed,ratio:done/(to-from),size:to-from};
 });
}
