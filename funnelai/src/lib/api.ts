export async function api(path: string, options?: RequestInit) {
  const headers = new Headers(options && options.headers);
  const token = sessionStorage.getItem("token");
  if (token && !headers.has("Authorization")) {
    headers.set("Authorization", "Bearer " + token);
  }
  // JSON string bodies must declare their type, otherwise Spring @RequestBody
  // rejects them with 415 Unsupported Media Type (e.g. customer merge).
  if (options && typeof options.body === "string" && options.body && !headers.has("Content-Type")) {
    headers.set("Content-Type", "application/json");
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
    if (response.status === 401 && path.indexOf("/api/auth/") !== 0) {
      window.dispatchEvent(new Event("funnelai-session-end"));
    }
    throw new Error(response.status === 415
      ? "Request format was not accepted. Please refresh the page and try again."
      : body.message || body.error || response.statusText || "Request failed");
  }
  return body;
}
