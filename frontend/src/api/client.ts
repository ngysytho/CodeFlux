import type{Page}from './types';
export class ApiError extends Error{
  constructor(readonly status:number,readonly code:string,message:string,readonly retryAfter?:string){super(message);}
}
export function errorMessage(error:unknown):string{
  if(error instanceof ApiError){
    const hint=error.status===401?'Sign in again.':error.status===403?'Your role does not allow this action.':error.status===404?'The resource is missing or no longer accessible.':error.status===409?'Refresh and review the conflicting state before retrying.':error.status===429?`Retry later${error.retryAfter?` (Retry-After: ${error.retryAfter}s)`:''}.`:error.status===503?'Service unavailable; retry when the backend is ready.':'';
    return `${error.message}${hint?' '+hint:''}`;
  }
  return error instanceof Error?error.message:'Request failed';
}
export function aborted(error:unknown){return error instanceof DOMException&&error.name==='AbortError';}
export class ApiClient{
  constructor(private token?:string,private unauthorized?:(token:string)=>void){}
  async request<T>(method:string,path:string,body?:unknown,signal?:AbortSignal):Promise<T>{
    let response:Response;const headers:Record<string,string>={};if(this.token)headers.Authorization=`Bearer ${this.token}`;if(body!==undefined)headers['Content-Type']='application/json';
    try{response=await fetch(`/api/v1${path}`,{method,signal,headers,...(body!==undefined?{body:JSON.stringify(body)}:{})});}
    catch(error){if(aborted(error))throw error;throw new ApiError(0,'NETWORK_ERROR','Cannot reach the Java backend. Check the Vite proxy and backend address.');}
    if(!response.ok){
      let payload:{code?:string;message?:string}={};try{payload=await response.json();}catch{}
      if(response.status===401&&this.token)this.unauthorized?.(this.token);
      throw new ApiError(response.status,payload.code||`HTTP_${response.status}`,payload.message||'Request failed',response.headers.get('Retry-After')??undefined);
    }
    if(response.status===204)return undefined as T;
    try{return await response.json() as T;}catch{throw new ApiError(response.status,'INVALID_RESPONSE','Backend returned an invalid JSON response.');}
  }
  get<T>(path:string,signal?:AbortSignal){return this.request<T>('GET',path,undefined,signal);}
  /** Flat-tree/member selectors need every actual page; fail explicitly instead of presenting a truncated tree. */
  async all<T>(path:string,signal?:AbortSignal):Promise<T[]>{
    const result:T[]=[];
    for(let page=0;page<100;page++){
      const data=await this.get<Page<T>>(`${path}${path.includes('?')?'&':'?'}page=${page}&size=100`,signal);
      if(!Array.isArray(data.content)||!Number.isSafeInteger(data.totalPages)||data.totalPages<0)throw new ApiError(0,'INVALID_PAGE','Invalid backend pagination contract.');
      result.push(...data.content);if(page+1>=data.totalPages)return result;
    }
    throw new ApiError(0,'DEMO_LIMIT','More than 10,000 rows; this lightweight demo cannot load the complete selector.');
  }
}
export const resourceId=(id:string)=>encodeURIComponent(id);
