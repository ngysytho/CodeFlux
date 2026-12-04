import{createContext,useContext,useEffect,useMemo,useRef,useState,type ReactNode}from 'react';
import{App as AntApp}from 'antd';
import{ApiClient}from '../api/client';
import{RestApi}from '../api/rest';
import{uuidPattern,type Profile,type Token}from '../api/types';
interface Session{token:string;profile:Profile;expiresAt:number}
interface Auth{session:Session|null;api:RestApi;login:(email:string,password:string)=>Promise<void>;register:(username:string,email:string,password:string)=>Promise<void>;logout:()=>void}
const Context=createContext<Auth|null>(null);
export function AuthProvider({children}:{children:ReactNode}){
  const[session,setSession]=useState<Session|null>(null);const tokenRef=useRef<string|undefined>(undefined),generation=useRef(0);const{message}=AntApp.useApp();
  function logout(){generation.current++;tokenRef.current=undefined;setSession(null);}
  const api=useMemo(()=>new RestApi(session?.token,failedToken=>{if(tokenRef.current===failedToken){generation.current++;tokenRef.current=undefined;setSession(null);void message.warning('Session expired. Pending edits remain on this device. Sign in again.');}}),[session?.token,message]);
  useEffect(()=>{if(!session)return;const timeout=setTimeout(()=>{if(tokenRef.current!==session.token)return;generation.current++;tokenRef.current=undefined;setSession(null);void message.info('Access token expired. Sign in again.');},Math.max(0,session.expiresAt-Date.now()));return()=>clearTimeout(timeout);},[session,message]);
  async function login(email:string,password:string){
    const attempt=++generation.current,publicApi=new ApiClient();const token=await publicApi.request<Token>('POST','/auth/login',{email,password});
    if(!token.accessToken||!Number.isFinite(token.expiresIn)||token.expiresIn<=0)throw Error('Invalid login response');
    const profile=await new ApiClient(token.accessToken).get<Profile>('/me');if(!uuidPattern.test(profile.id)||typeof profile.username!=='string'||typeof profile.email!=='string')throw Error('Invalid profile response');if(attempt!==generation.current)return;
    tokenRef.current=token.accessToken;setSession({token:token.accessToken,profile,expiresAt:Date.now()+token.expiresIn*1000});
  }
  async function register(username:string,email:string,password:string){await new ApiClient().request<Profile>('POST','/auth/register',{username,email,password});await login(email,password);}
  return <Context.Provider value={{session,api,login,register,logout}}>{children}</Context.Provider>;
}
export function useAuth(){const value=useContext(Context);if(!value)throw Error('Auth provider missing');return value;}
