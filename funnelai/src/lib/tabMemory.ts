import { useCallback, useEffect, useState } from "react";

/**
 * Remember where the user was (page tab / sub-tab) across a refresh.
 *
 * Priority on load: explicit URL param (deep link wins) > localStorage
 * (last tab the user picked) > the page's own fallback. Picking a tab
 * writes both the URL (?<key>=<value>, replaceState so Back is not
 * polluted) and localStorage, so refresh, reopen and shared links all
 * land on the same tab. Other URL params and the hash are preserved.
 */

export function tabStorageKey(key: string): string {
  return "antcore:tab:" + key;
}

export function rememberedTabValue<T extends string>(
  fallback: T,
  allowed: readonly T[],
  urlValue: string | null,
  storedValue: string | null
): T {
  if (urlValue && allowed.indexOf(urlValue as T) >= 0) return urlValue as T;
  if (storedValue && allowed.indexOf(storedValue as T) >= 0) return storedValue as T;
  return fallback;
}

function readStored(key: string): string | null {
  try {
    return window.localStorage.getItem(tabStorageKey(key));
  } catch {
    return null;
  }
}

function readUrl(key: string): string | null {
  try {
    return new URLSearchParams(window.location.search).get(key);
  } catch {
    return null;
  }
}

/** True when the user already picked this tab before (URL or storage). */
export function hasRememberedTab(key: string): boolean {
  return !!(readUrl(key) || readStored(key));
}

function writeTab(key: string, value: string) {
  try {
    if (value) window.localStorage.setItem(tabStorageKey(key), value);
    else window.localStorage.removeItem(tabStorageKey(key));
  } catch {
    /* private mode: the URL still remembers */
  }
  try {
    const params = new URLSearchParams(window.location.search);
    if (value) params.set(key, value);
    else params.delete(key);
    const query = params.toString();
    window.history.replaceState(
      {},
      "",
      window.location.pathname + (query ? "?" + query : "") + window.location.hash
    );
  } catch {
    /* non-browser: nothing to write */
  }
}

export function useRememberedTab<T extends string>(
  key: string,
  fallback: T,
  allowed: readonly T[]
): [T, (next: T) => void] {
  const [value, setValue] = useState<T>(() =>
    rememberedTabValue(fallback, allowed, readUrl(key), readStored(key))
  );

  const set = useCallback(
    (next: T) => {
      setValue(next);
      writeTab(key, next);
    },
    [key]
  );

  // Back/forward or a pasted deep link changes the URL param: follow it.
  useEffect(() => {
    const onPop = () => {
      const fromUrl = readUrl(key);
      if (fromUrl && allowed.indexOf(fromUrl as T) >= 0) setValue(fromUrl as T);
    };
    window.addEventListener("popstate", onPop);
    return () => window.removeEventListener("popstate", onPop);
    // allowed is a literal list at every call site; key identifies the tab.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key]);

  return [value, set];
}
