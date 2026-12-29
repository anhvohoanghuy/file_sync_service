import vinext from "vinext";
import { defineConfig } from "vite";
// Self-hosted React/Vinext build; no generated Sites/Cloudflare bindings required.
export default defineConfig({plugins:[vinext()]});