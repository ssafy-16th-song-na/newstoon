// Isolated UI exercise. No proxy, upstream credentials or model requests.
import express from "express";
import { readFile } from "node:fs/promises";
import { resolve } from "node:path";
import sample from "../../docs/api/examples/global-voices.json" with { type: "json" };

const app = express();
const api = "/api/admin/batch/executions";
const history = [];
const html = (await readFile("dist/index.html", "utf8")).replace('<div id="root">', '<aside style="position:fixed;right:0;top:0;z-index:100;background:#fce4aa;color:black;padding:6px;font-size:12px">화면 테스트 전용 · 외부 전송 및 실제 게시 없음</aside><div id="root">');
app.use(express.json());
app.get("/api/admin/verify", (_, res) => res.json({ authenticated: true, adminEmail: "demo@example.test" }));
app.get("/api/batch/options", (_, res) => res.json({ gmsEnabled: true }));

function record(result, provider = "GLOBAL_VOICES", mode = "GMS", previousExecutionId = null) {
  const executionId = String(history.length + 1);
  const running = result === "STARTED";
  const failed = ["FAILED", "BLOCKED"].includes(result);
  const createdAt = new Date().toISOString().slice(0, 19);
  const cuts = ["BLOCKED", "NO_CANDIDATE"].includes(result) ? 0 : running || failed ? 2 : 4;
  const status = running ? "STARTED" : failed ? "FAILED" : "COMPLETED";
  const steps = ["collect", "storyboard", "images", "publish"].slice(0, cuts === 0 ? 1 : cuts === 4 ? 4 : 3)
    .map(name => ({ name, status: name === "images" || result === "BLOCKED" ? status : "COMPLETED",
      startedAt: createdAt, endedAt: running ? null : createdAt,
      readCount: name === "collect" ? 1 : 0, writeCount: name === "images" ? cuts : 0,
      filterCount: 0, skipCount: 0, rollbackCount: 0 }));
  history.unshift({
    executionId, previousExecutionId, result, status, steps, createdAt, endedAt: running ? null : createdAt,
    generation: { provider, mode, completedCuts: cuts, selection: cuts ? "NEW" : null, collected: cuts ? 1 : 0,
      storyboardStatus: cuts ? "COMPLETED" : null, reviewRequired: result === "FAILED",
      validationStatus: running ? "IN_PROGRESS" : failed ? "INCOMPLETE" : cuts ? "PASSED" : "NOT_STARTED",
      attempts: mode === "MOCK" || !cuts ? 0 : previousExecutionId ? 2 : 4,
      reusedCuts: previousExecutionId ? 2 : 0, calls: [], published: result === "PUBLISHED",
      toonId: result === "PUBLISHED" ? sample.id : null },
    failure: result === "BLOCKED" ? { step: "collect", reason: "LIMIT_EXCEEDED", message: "생성 한도를 확인해 주세요." } : null,
  });
  return history[0];
}

record("BLOCKED");
record("NO_CANDIDATE");
record("MOCK_COMPLETED", "POLICY_BRIEFING", "MOCK");

app.get(api, (req, res) => {
  const { status, page, size } = req.query;
  const rows = history.filter(r => !status || r.status === status);
  const start = page * size;
  res.json({ items: rows.slice(start, start + Number(size)), totalElements: rows.length,
    hasNext: start + Number(size) < rows.length });
});
app.get(api + "/:id", (req, res) => {
  const row = history.find(r => r.executionId === req.params.id);
  if (row) res.json(row);
  else res.status(404).json({ code: "EXECUTION_NOT_FOUND" });
});
app.post("/api/batch/run", (req, res) => {
  const { mode, provider } = req.body;
  const row = record(mode === "MOCK" ? "MOCK_COMPLETED" : "STARTED", provider, mode);
  res.status(202).json({ executionId: row.executionId });
  if (mode === "GMS") setTimeout(() => {
    row.status = row.result = "FAILED";
    row.endedAt = new Date().toISOString().slice(0, 19);
    row.steps.at(-1).status = "FAILED";
    row.generation.validationStatus = "INCOMPLETE";
    row.generation.reviewRequired = true;
    row.failure = { step: "images", cut: 3, reason: "REQUEST_FAILED", message: "외부 요청 처리에 실패했습니다." };
  }, 12000);
});
app.post("/api/batch/executions/:id/retry", (req, res) => {
  const row = history.find(r => r.executionId === req.params.id);
  if (row?.generation.reviewRequired && !req.body.confirmNotSent) return res.status(409).json({ code: "REVIEW_REQUIRED" });
  if (!row || row.status !== "FAILED") return res.status(409).json({ code: "NOT_RETRYABLE" });
  const next = record("PUBLISHED", row.generation.provider, "GMS", req.params.id);
  res.status(202).json({ executionId: next.executionId });
});
app.get("/api/toons/" + sample.id, (_, res) => res.set("X-NewsToon-Mock", "1").json(sample));
app.get("/images/toons/101-v1/:file", (req, res) => {
  const number = Number.parseInt(req.params.file, 10);
  res.type("svg").send(`<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 480 600">
    <rect width="480" height="600" fill="#e3dfd0"/><text x="240" y="300" font-size="32" text-anchor="middle">TEST · ${number} / 4</text></svg>`);
});
app.use("/api", (_, res) => res.status(404).json({ code: "DEMO_ONLY" }));
app.use(express.static(resolve("dist"), { index: false }));
app.get("*", (_, res) => res.send(html));
app.listen(3220, "127.0.0.1", () => console.log("UI demo only · http://127.0.0.1:3220/admin/batch"));
