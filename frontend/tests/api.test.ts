import test from 'node:test';
import assert from 'node:assert/strict';
import{ApiClient,ApiError,errorMessage}from '../src/api/client.ts';
import{RestApi}from '../src/api/rest.ts';
function response(value:unknown,status=200,headers:Record<string,string>={}){return new Response(status===204?null:JSON.stringify(value),{status,headers:{'Content-Type':'application/json',...headers}});}
test('fetch uses in-memory bearer header, never URL; DELETE handles 204',async()=>{
  const original=globalThis.fetch;const calls:{url:string;options:RequestInit|undefined}[]=[];
  globalThis.fetch=async(input,options)=>{calls.push({url:String(input),options});return response(null,204);};
  try{await new RestApi('test-token').deleteFile('file-id');assert.equal(calls[0]!.url,'/api/v1/files/file-id');assert.ok(!calls[0]!.url.includes('test-token'));assert.equal((calls[0]!.options!.headers as Record<string,string>).Authorization,'Bearer test-token');assert.equal(calls[0]!.options!.method,'DELETE');}finally{globalThis.fetch=original;}
});
test('401 reports exact failed token; 429 preserves retry guidance',async()=>{
  const original=globalThis.fetch;let expired='';globalThis.fetch=async()=>response({code:'UNAUTHORIZED',message:'Expired'},401);
  try{await assert.rejects(new ApiClient('old-token',value=>{expired=value;}).get('/me'),ApiError);assert.equal(expired,'old-token');
    globalThis.fetch=async()=>response({code:'RATE_LIMITED',message:'Try later'},429,{'Retry-After':'15'});
    await assert.rejects(new ApiClient().get('/me'),(error:unknown)=>error instanceof ApiError&&error.status===429&&errorMessage(error).includes('15'));
  }finally{globalThis.fetch=original;}
});
test('file selector reads every actual backend page and fails malformed pagination',async()=>{
  const original=globalThis.fetch;const calls:string[]=[];globalThis.fetch=async input=>{const url=String(input);calls.push(url);const page=Number(new URL(url,'http://test').searchParams.get('page'));return response({content:[{id:`file-${page}`}],page,size:100,totalElements:3,totalPages:3});};
  try{const files=await new ApiClient().all<{id:string}>('/workspaces/wid/files');assert.deepEqual(files.map(file=>file.id),['file-0','file-1','file-2']);assert.equal(calls.length,3);
    globalThis.fetch=async()=>response({content:[],totalPages:'invalid'});await assert.rejects(new ApiClient().all('/workspaces/wid/files'),ApiError);
  }finally{globalThis.fetch=original;}
});
test('PATCH explicitly clears nullable fields and replaces task links',async()=>{
  const original=globalThis.fetch;let payload:unknown;globalThis.fetch=async(_input,options)=>{payload=JSON.parse(String(options?.body));return response({});};
  try{await new RestApi('token').updateTask('tid',{title:'Task',description:null,assignedTo:null,status:'DONE',fileIds:[]});assert.deepEqual(payload,{title:'Task',description:null,assignedTo:null,status:'DONE',fileIds:[]});}finally{globalThis.fetch=original;}
});
