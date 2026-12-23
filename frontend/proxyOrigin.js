// Only the local HTTPS terminator can supply forwarding metadata in production.
export function configureOrigin(app, host) {
  if (!host) return;
  if (!/^[a-z0-9][a-z0-9.-]+[a-z0-9]$/.test(host)) throw Error("Invalid public host");
  app.set("trust proxy", (ip, hop) => hop === 0 && ip === "127.0.0.1");
  app.use(["/api/admin", "/api/batch"], (req, res, next) => {
    if (req.socket.remoteAddress !== "127.0.0.1" || !req.secure ||
        req.get("Host") !== host || req.get("X-Forwarded-Proto") !== "https" ||
        req.get("X-Forwarded-Host") !== host) {
      return res.status(403).json({ code: "ACCESS_DENIED" });
    }
    next();
  });
}
