import React from "react";
import ReactDOM from "react-dom/client";
import App from "./App";
import { captureInstallPrompt, registerServiceWorker } from "./lib/pwa";
import "./index.css";

class ErrorBoundary extends React.Component<{ children: React.ReactNode }, { failed: boolean }> {
  state = { failed: false };
  static getDerivedStateFromError() { return { failed: true }; }
  componentDidCatch(error: unknown) { console.error("Antcore UI error", error); }
  render() {
    if (!this.state.failed) return this.props.children;
    return (
      <div style={{ minHeight: "100vh", display: "flex", alignItems: "center", justifyContent: "center", padding: 24, color: "#e2e8f0", fontFamily: "Manrope, sans-serif" }}>
        <div style={{ maxWidth: 420, textAlign: "center" }}>
          <h1 style={{ fontSize: 22, marginBottom: 8 }}>Something went wrong</h1>
          <p style={{ color: "#94a3b8", marginBottom: 20 }}>The page hit an error. Reload to continue — your data is safe.</p>
          <button type="button" onClick={() => window.location.reload()} style={{ borderRadius: 999, border: 0, padding: "10px 22px", fontWeight: 700, cursor: "pointer", background: "linear-gradient(90deg,#d8b46a,#f1dba4)", color: "#1a1206" }}>Reload</button>
        </div>
      </div>
    );
  }
}

captureInstallPrompt();
registerServiceWorker();

ReactDOM.createRoot(document.getElementById("root")!).render(
  <React.StrictMode>
    <ErrorBoundary>
      <App />
    </ErrorBoundary>
  </React.StrictMode>
);
