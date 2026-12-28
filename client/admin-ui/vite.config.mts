import { defineConfig } from "vite";
import { resolve } from "node:path";
export default defineConfig({
 publicDir:false,define:{"process.env.NODE_ENV":JSON.stringify("production")},
 build:{outDir:resolve(__dirname,"../../src/main/resources/static/admin/assets"),emptyOutDir:true,
  lib:{entry:resolve(__dirname,"main.tsx"),formats:["es"],fileName:()=>"admin.js",cssFileName:"admin"},
  minify:true,target:"es2020",sourcemap:false}
});
