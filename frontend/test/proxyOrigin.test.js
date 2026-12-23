import test from "node:test";
import assert from "node:assert/strict";
import { once } from "node:events";
import express from "express";
import { configureOrigin } from "../proxyOrigin.js";
import { adminProxy } from "../adminProxy.js";

test("Caddy admin API accepts only matching HTTPS origin and forwarding headers", async t => {
  const app = express();
  const host = "news.example.org";
  configureOrigin(app, host);
  app.use(adminProxy());
  const server = app.listen(0, "127.0.0.1");
  await once(server, "listening");
  t.after(() => server.close());
  const url = "http://127.0.0.1:" + server.address().port + "/api/admin/notices";
  const headers = {
    Host: host, Origin: "https://" + host,
    "X-Forwarded-Proto": "https", "X-Forwarded-Host": host, "X-NewsToon-Admin": "1",
  };
  const { get } = await import("node:http");
  const status = overrides => new Promise((resolve, reject) => {
    get(url, { headers: { ...headers, ...overrides } }, response => {
      response.resume();
      resolve(response.statusCode);
    }).on("error", reject);
  });
  assert.equal(await status({}), 401);
  for (const bad of [{ Origin: "https://other.example.org" }, { Host: "other.example.org" },
    { "X-Forwarded-Host": "example.org" }, { "X-Forwarded-Proto": "https,http" }]) {
    assert.equal(await status(bad), 403);
  }
  const trust = app.get("trust proxy");
  assert.equal(trust("127.0.0.1", 0), true);
  assert.equal(trust("127.0.0.1", 1), false);
  assert.equal(trust("192.0.2.1", 0), false);
});
