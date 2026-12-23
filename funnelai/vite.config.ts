import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { defineConfig, type Connect, type Plugin } from "vite";
import react from "@vitejs/plugin-react";

const publicDir = path.join(path.dirname(fileURLToPath(import.meta.url)), "public");
const landingFile = path.join(publicDir, "landing.html");
const privacyFile = path.join(publicDir, "privacy.html");
const termsFile = path.join(publicDir, "terms.html");
const aiBrainFile = path.join(publicDir, "ai-brain.html");
const industriesFile = path.join(publicDir, "industries.html");

function pathnameOf(req: Connect.IncomingMessage) {
  const raw = req.url || "/";
  const queryAt = raw.indexOf("?");
  return queryAt === -1 ? raw : raw.slice(0, queryAt);
}

function searchOf(req: Connect.IncomingMessage) {
  const raw = req.url || "/";
  const queryAt = raw.indexOf("?");
  return queryAt === -1 ? "" : raw.slice(queryAt);
}

function sendLanding(req: Connect.IncomingMessage, res: Connect.ServerResponse, next: Connect.NextFunction) {
  const pathname = pathnameOf(req);
  const search = searchOf(req);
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

function sendPrivacy(req: Connect.IncomingMessage, res: Connect.ServerResponse, next: Connect.NextFunction) {
  const pathname = pathnameOf(req);
  if (pathname === "/privacy.html") {
    res.statusCode = 301;
    res.setHeader("Location", "/privacy");
    res.end();
    return;
  }
  if (pathname !== "/privacy") {
    next();
    return;
  }
  res.setHeader("Content-Type", "text/html; charset=utf-8");
  fs.createReadStream(privacyFile).pipe(res);
}

function sendAiBrain(req: Connect.IncomingMessage, res: Connect.ServerResponse, next: Connect.NextFunction) {
  const pathname = pathnameOf(req);
  if (pathname === "/ai-brain.html") {
    res.statusCode = 301;
    res.setHeader("Location", "/ai-brain");
    res.end();
    return;
  }
  if (pathname !== "/ai-brain") {
    next();
    return;
  }
  res.setHeader("Content-Type", "text/html; charset=utf-8");
  fs.createReadStream(aiBrainFile).pipe(res);
}

function sendIndustries(req: Connect.IncomingMessage, res: Connect.ServerResponse, next: Connect.NextFunction) {
  let pathname = pathnameOf(req);
  if (pathname.length > 1 && pathname.endsWith("/")) pathname = pathname.slice(0, -1);
  if (pathname === "/industries.html") {
    res.statusCode = 301;
    res.setHeader("Location", "/industries");
    res.end();
    return;
  }
  const nested = pathname.startsWith("/industries/") ? pathname.slice("/industries/".length) : "";
  const isIndex = pathname === "/industries";
  const isPage = nested.length > 0 && !nested.includes("/") && !nested.includes(".");
  if (!isIndex && !isPage) {
    next();
    return;
  }
  res.setHeader("Content-Type", "text/html; charset=utf-8");
  fs.createReadStream(industriesFile).pipe(res);
}

function sendTerms(req: Connect.IncomingMessage, res: Connect.ServerResponse, next: Connect.NextFunction) {
  const pathname = pathnameOf(req);
  if (pathname === "/terms.html") {
    res.statusCode = 301;
    res.setHeader("Location", "/terms");
    res.end();
    return;
  }
  if (pathname !== "/terms") {
    next();
    return;
  }
  res.setHeader("Content-Type", "text/html; charset=utf-8");
  fs.createReadStream(termsFile).pipe(res);
}

function marketingRoutes(): Plugin {
  return {
    name: "antcore-marketing-routes",
    configureServer(server) {
      server.middlewares.use(sendPrivacy);
      server.middlewares.use(sendTerms);
      server.middlewares.use(sendAiBrain);
      server.middlewares.use(sendIndustries);
      server.middlewares.use(sendLanding);
    },
    configurePreviewServer(server) {
      server.middlewares.use(sendPrivacy);
      server.middlewares.use(sendTerms);
      server.middlewares.use(sendAiBrain);
      server.middlewares.use(sendIndustries);
      server.middlewares.use(sendLanding);
    }
  };
}

export default defineConfig({
  plugins: [marketingRoutes(), react()],
  build: {
    // iPhone Safari: transpile optional chaining / catch binding / logical
    // assignment instead of shipping syntax older Safari cannot parse.
    target: ["es2018", "safari12"]
  },
  server: {
    port: 5173,
    proxy: {
      "/api": "http://localhost:8080"
    }
  }
});
