import { useRef, useState } from "react";

export function useActionLock() {
  const [busy, setBusy] = useState("");
  const lock = useRef("");
  function start(key: string) {
    if (lock.current) return false;
    lock.current = key;
    setBusy(key);
    return true;
  }
  function finish() {
    lock.current = "";
    setBusy("");
  }
  function held() {
    return lock.current !== "";
  }
  return { busy, start, finish, held };
}
