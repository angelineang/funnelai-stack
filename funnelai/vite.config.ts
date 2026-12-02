import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { defineConfig, type Connect, type Plugin } from "vite";
import react from "@vitejs/plugin-react";

const landingFile = path.join(path.dirname(fileURLToPath(import.meta.url)), "public", "landing.html");

function sendLanding(req: Connect.IncomingMessage, res: Connect.ServerResponse, next: Connect.NextFunction) {
  const raw = req.url || "/";
  const queryAt = raw.indexOf("?");
  const pathname = queryAt === -1 ? raw : raw.slice(0, queryAt);
  const search = queryAt === -1 ? "" : raw.slice(queryAt);
  if (pathname !== "/") {
    next();
    return;
  }
  if (/(?:^|[?&])(?:session_id|billing)=/.test(search)) {
    res.statusCode = 302;
    res.setHeader("Location", "/login" + search);
    res.end();
    return;
  }
  res.setHeader("Content-Type", "text/html; charset=utf-8");
  fs.createReadStream(landingFile).pipe(res);
}

function landingAtRoot(): Plugin {
  return {
    name: "antcore-landing-root",
    configureServer(server) {
      server.middlewares.use(sendLanding);
    },
    configurePreviewServer(server) {
      server.middlewares.use(sendLanding);
    }
  };
}

export default defineConfig({
  plugins: [landingAtRoot(), react()],
  server: {
    port: 5173,
    proxy: {
      "/api": "http://localhost:8080"
    }
  }
});
