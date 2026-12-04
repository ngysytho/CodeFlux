import {defineConfig,loadEnv} from 'vite';
import tailwindcss from '@tailwindcss/vite';
export default defineConfig(({mode})=>{
  const env=loadEnv(mode,process.cwd(),'');
  return {plugins:[tailwindcss()],server:{host:'127.0.0.1',proxy:{
    '/api':{target:env.API_PROXY_TARGET||'http://localhost:8080'},
    '/ws':{target:env.GATEWAY_PROXY_TARGET||'ws://localhost:8081',ws:true},
  }}};
});
