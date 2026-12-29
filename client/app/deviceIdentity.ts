export const DEVICE_KEY = "relay.deviceId";

/** Stable random browser installation identifier. Not a credential or hardware fingerprint. */
export function getDeviceId(storage:Pick<Storage,"getItem"|"setItem">, create:()=>string):string {
  const current=storage.getItem(DEVICE_KEY);
  if(current && /^[A-Za-z0-9][A-Za-z0-9._:-]{0,127}$/.test(current) && !["web-client","local-device","default","unknown"].includes(current.toLowerCase())) return current;
  const next=create();
  storage.setItem(DEVICE_KEY,next);
  return next;
}
