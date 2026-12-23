import dotenv from "dotenv";
import express from "express";
import { readFileSync } from "node:fs";
import path from "path";
import { fileURLToPath } from "url";
import { configureOrigin } from "./proxyOrigin.js";
import { adminProxy } from "./adminProxy.js";

dotenv.config();

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const app = express();
const PORT = Number(process.env.PORT) || 3000;
const HOST = (process.env.HOST || "127.0.0.1").trim() || "127.0.0.1";
app.use(express.json({
  limit: "256kb",
  verify(req, _res, bytes) {
    // Preserve duplicate keys for strict validation in Spring.
    if (req.method === "POST" && req.path.endsWith("/view-events")) req.viewEventBody = bytes;
    if (req.method === "PATCH" && req.path === "/api/auth/me/age-group") req.ageGroupBody = bytes;
  },
}));

const mockFeed = process.env.NODE_ENV !== "production" && process.argv.includes("--mock-feed");

async function startServer() {
  if (mockFeed) {
    const { accounts } = await import("./mocks/accounts.js");
    app.use(accounts);
    const { feedMock } = await import("./mocks/feed.js");
    app.use("/api/toons", (_req, res, next) => {
      res.set("X-NewsToon-Mock", "1");
      next();
    }, feedMock);
    app.use(["/api/admin", "/api/batch"], (_req, res) => res.status(503).json({ code: "FEED_ONLY" }));
  } else {
    configureOrigin(app, process.env.NEWSTOON_PUBLIC_HOST);
    app.use(adminProxy());
  }
  if (process.env.NODE_ENV !== "production") {
    const { createServer: createViteServer } = await import("vite");
    const vite = await createViteServer({
      define: { "import.meta.env.NEWSTOON_DEMO": mockFeed },
      server: { middlewareMode: true },
      appType: "spa",
    });
    app.use(vite.middlewares);
  } else {
    const distPath = path.resolve(__dirname, "dist");
    const index = path.join(distPath, "index.html");
    if (process.argv.includes("--offline-demo")) {
      // 시연 PC에서는 시스템 글꼴을 쓰고 기사·이미지·채팅은 같은 출처의 프록시만 사용한다.
      const html = readFileSync(index, "utf8").replace(/<link\b[^>]*href="https:\/\/fonts\.(?:googleapis|gstatic)\.com[^"]*"[^>]*>/gi, "");
      const page = (_req, res) => res.set("Content-Security-Policy",
        "default-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' blob: data:").send(html);
      app.get(["/", "/index.html"], page);
      app.use(express.static(distPath, { index: false }));
      app.get("*", page);
    } else {
      app.use(express.static(distPath));
      app.get("*", (_req, res) => res.sendFile(index));
    }
  }

  app.listen(PORT, HOST, () => {
    console.log(`NewsToon server listening on http://${HOST}:${PORT}`);
  });
}

startServer();
