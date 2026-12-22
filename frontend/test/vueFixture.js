import vue from "@vitejs/plugin-vue";
import { createServer } from "vite";

// Load real Vue templates without binding a port or starting an HMR watcher.
export async function vueFixture(t, demo = false) {
  const vite = await createServer({
    configFile: false, plugins: [vue()], appType: "custom", optimizeDeps: { noDiscovery: true },
    define: { "import.meta.env.NEWSTOON_DEMO": demo },
    server: { middlewareMode: true, ws: false, hmr: false, watch: null },
  });
  t.after(() => vite.close());
  return vite;
}
