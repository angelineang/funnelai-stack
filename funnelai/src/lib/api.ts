export async function api(path: string, options?: RequestInit) {
  const headers = new Headers(options && options.headers);
  const token = sessionStorage.getItem("token");
  if (token && !headers.has("Authorization")) {
    headers.set("Authorization", "Bearer " + token);
  }
  const response = await fetch(path, { ...options, headers });
  const text = await response.text();
  let body: any = {};
  if (text) {
    try {
      body = JSON.parse(text);
    } catch {
      if (!response.ok) {
        throw new Error(response.statusText || "Request failed");
      }
      throw new Error("Unexpected response");
    }
  }
  if (!response.ok) {
    if (response.status === 401 && path.indexOf("/api/auth/login") !== 0) {
      window.dispatchEvent(new Event("funnelai-session-end"));
    }
    throw new Error(body.message || body.error || response.statusText || "Request failed");
  }
  return body;
}
